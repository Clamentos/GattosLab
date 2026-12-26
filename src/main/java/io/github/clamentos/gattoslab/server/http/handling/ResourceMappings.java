package io.github.clamentos.gattoslab.server.http.handling;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.configuration.components.HttpProxy;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.server.http.handling.components.MimeType;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.Api;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.Resource;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.StaticResource;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;

///..
import lombok.Getter;

///
@Getter

///
public final class ResourceMappings {

    ///
    private final Map<String, Map<String, StaticResource>> publicResourcesMappings;
    private final Map<String, Map<String, StaticResource>> privateResourcesMappings;

    ///..
    private final Map<String, Pair<HttpProxy, Void>> knownPublicDomains;
    private final Map<String, Pair<HttpProxy, Void>> knownPrivateDomains;

    ///
    public ResourceMappings(final ApplicationProperties applicationProperties) throws IOException, NoSuchAlgorithmException {

        final Logger logger = new Logger();
        final MessageDigest cspHasher = MessageDigest.getInstance("SHA-256");
        final String resourcesSubpathHook = applicationProperties.getResourcesSubpathHook();
        final String diskBasedResourcesPathPrefix = applicationProperties.getDiskBasedResourcesPathPrefix();
        final String downloadBasedResourcesPathPrefix = applicationProperties.getDownloadBasedResourcesPathPrefix();
        final Map<Path, Set<String>> publicResources = applicationProperties.getPublicResources();
        final Map<Path, Set<String>> privateResources = applicationProperties.getPrivateResources();

        this.publicResourcesMappings = this.generateDomainResourceMappings(

            logger,
            cspHasher,
            publicResources,
            resourcesSubpathHook,
            diskBasedResourcesPathPrefix,
            downloadBasedResourcesPathPrefix,
            false
        );

        this.privateResourcesMappings = this.generateDomainResourceMappings(

            logger,
            cspHasher,
            privateResources,
            resourcesSubpathHook,
            diskBasedResourcesPathPrefix,
            downloadBasedResourcesPathPrefix,
            true
        );

        this.knownPublicDomains = this.generateKnownDomains(publicResources, applicationProperties.getHttpPublicProxyServers());
        this.knownPrivateDomains = this.generateKnownDomains(privateResources, applicationProperties.getHttpPrivateProxyServers());

        final Pair<HttpProxy, Void> placeholder = new Pair<>(null, null);

        for(final String privateApiDomain : applicationProperties.getPrivateApiDomains()) {

            this.knownPrivateDomains.put(privateApiDomain, placeholder);
        }

        logger.info("Public site structure: " + this.publicResourcesMappings);
        logger.info("Private site structure: " + this.privateResourcesMappings);
    }

    ///
    public Resource getPublic(final String domain, final String path) {

        final Map<String, StaticResource> domainMappings = this.publicResourcesMappings.get(domain);
        if(domainMappings == null) return null;

        return domainMappings.get(path);
    }

    ///..
    public Resource getPrivate(final String domain, final String path) {

        final Map<String, StaticResource> domainMappings = this.privateResourcesMappings.get(domain);
        if(domainMappings == null) return null;

        final StaticResource resource = domainMappings.get(path);
        if(resource != null) return resource;

        return Api.decode(path);
    }

    ///..
    public Pair<HttpProxy, Void> getPublicDomainInformation(final String domain) {

        return this.knownPublicDomains.get(domain);
    }

    ///..
    public Pair<HttpProxy, Void> getPrivateDomainInformation(final String domain) {

        return this.knownPrivateDomains.get(domain);
    }

    ///.
    private Map<String, Map<String, StaticResource>> generateDomainResourceMappings(

        final Logger logger,
        final MessageDigest cspHasher,
        final Map<Path, Set<String>> resources,
        final String resourcesSubpathHook,
        final String diskBasedResourcesPathPrefix,
        final String downloadBasedResourcesPathPrefix,
        final boolean isPrivate

    ) throws IOException {

        final Map<String, Map<String, StaticResource>> domainResourceMappings = new HashMap<>();
        int domainCounter = 0;

        for(final Entry<Path, Set<String>> resourceMapping : resources.entrySet()) {

            final Set<String> domains = resourceMapping.getValue();
            domainCounter += domains.size();

            final Map<String, StaticResource> mappings = this.generateResourceMappings(

                logger,
                cspHasher,
                resourceMapping.getKey(),
                domains,
                resourcesSubpathHook,
                diskBasedResourcesPathPrefix,
                downloadBasedResourcesPathPrefix,
                isPrivate
            );

            for(final String domain : domains) {

                domainResourceMappings.computeIfAbsent(domain, _ -> new HashMap<>()).putAll(mappings);
            }
        }

        if(domainCounter > domainResourceMappings.size()) {

            logger.warning("Some resource mappings share the same domain, they have been merged");
        }

        return domainResourceMappings;
    }

    ///..
    private Map<String, StaticResource> generateResourceMappings(

        final Logger logger,
        final MessageDigest cspHasher,
        final Path siteResources,
        final Set<String> domains,
        final String resourcesSubpathHook,
        final String siteDiskBasedResourcesPathPrefix,
        final String downloadBasedResourcesPathPrefix,
        final boolean isPrivate

    ) throws IOException {

        final Path[] sitePaths = this.walk(siteResources);
        final Map<String, StaticResource> mappings = HashMap.newHashMap(sitePaths.length + 2);

        long compressedSiteSize = 0;

        for(final Path prefixedPath : sitePaths) {

            int idx = 2;

            for(final Path segment : prefixedPath) {

                if(segment.toString().equals(resourcesSubpathHook)) break;
                idx++;
            }

            final String path = File.separatorChar + prefixedPath.subpath(idx, prefixedPath.getNameCount()).toString();

            final MimeType mimeType = this.decodeMimeType(path, logger);
            final Path diskPath = path.contains(siteDiskBasedResourcesPathPrefix) ? prefixedPath : null;
            final String cspHeaderValue = this.calculateCspHeader(mimeType, prefixedPath, cspHasher);
            final byte[] compressedContent = diskPath == null ? this.compress(prefixedPath) : null;
            final boolean isAttachment = path.contains(downloadBasedResourcesPathPrefix);
            final boolean isAuthenticated = isPrivate && !path.contains(ApplicationProperties.LOGIN_PATH);
            final boolean isCacheable = !isAttachment && !isAuthenticated && !path.contains(ApplicationProperties.LOGIN_PATH);

            mappings.put(path.replace('\\', '/'), new StaticResource(

                mimeType,
                diskPath,
                cspHeaderValue,
                compressedContent,
                isAttachment,
                isAuthenticated,
                isCacheable
            ));

            if(compressedContent != null) compressedSiteSize += compressedContent.length;
        }

        final StaticResource homepage = mappings.get(ApplicationProperties.HOMEPAGE_PATH);

        if(homepage != null) {

            mappings.put("", homepage);
            mappings.put("/", homepage);
        }

        logger.info("Site " + siteResources + " size for domains: " + domains + ": " + GenericUtils.formatSize(compressedSiteSize));
        return mappings;
    }

    ///..
    private Map<String, Pair<HttpProxy, Void>> generateKnownDomains(final Map<Path, Set<String>> resources, final Set<HttpProxy> httpProxyServers) {

        final Pair<HttpProxy, Void> resourcesConfig = new Pair<>(null, null);
        final Map<String, Pair<HttpProxy, Void>> mappings = new HashMap<>();

        for(final Set<String> domains : resources.values()) {

            for(final String domain : domains) {

                mappings.put(domain, resourcesConfig);
            }
        }

        for(final HttpProxy httpProxyServer : httpProxyServers) {

            mappings.put(httpProxyServer.getDomain(), new Pair<>(httpProxyServer, null));
        }

        return mappings;
    }

    ///..
    private Path[] walk(final Path resources) throws IOException {

        try(final Stream<Path> stream = Files.walk(resources)) {

            return stream.filter(Files::isRegularFile).toArray(Path[]::new);
        }
    }

    ///..
    private byte[] compress(final Path resourcePath) throws IOException {

        try(final InputStream resourceStream = Files.newInputStream(resourcePath)) {

            if(resourceStream == null) throw new IOException("Resource '" + resourcePath + "' not found");

            final ByteArrayOutputStream resourceBytes = new ByteArrayOutputStream();
            final GZIPOutputStream compressor = new GZIPOutputStream(resourceBytes);

            compressor.write(resourceStream.readAllBytes());
            compressor.close();

            return resourceBytes.toByteArray();
        }
    }

    ///..
    private MimeType decodeMimeType(final String path, final Logger logger) {

        MimeType mimeType = MimeType.decode(GenericUtils.fastSplit(path, '.').getLast());

        if(mimeType == null) {

            logger.warning("Could not decode the mime type for '" + path + "', defaulting to TEXT");
            mimeType = MimeType.TXT;
        }

        return  mimeType;
    }

    ///..
    private String calculateCspHeader(final MimeType mimeType, final Path path, final MessageDigest cspHasher)
    throws IOException, IllegalArgumentException {

        String cspHeaderValue = null;

        if(mimeType == MimeType.HTML) {

            String cspScriptHashes = this.calculateCspHashes(path, "<script", "</script>", cspHasher);
            String cspStyleHashes = this.calculateCspHashes(path, "<style", "</style>", cspHasher);

            if(cspScriptHashes != null || cspStyleHashes != null) {

                cspHeaderValue =

                    "default-src 'self'; " +
                    (cspScriptHashes != null ? ("script-src 'self' " + cspScriptHashes + " ") : "") +
                    (cspStyleHashes != null ? ("style-src 'self' " + cspStyleHashes + " ") : "") +
                    "img-src 'self' data:; object-src 'none'; base-uri 'none';"
                ;
            }
        }

        return cspHeaderValue;
    }

    ///..
    private String calculateCspHashes(final Path path, final String startPattern, final String endPattern, final MessageDigest cspHasher)
    throws IOException, IllegalArgumentException {

        final String html = Files.readString(path);
        final String[] splits = html.split(startPattern);
        final int patternLength = startPattern.length();

        if(splits.length > 1) {

            final MutableString buffer = new MutableString(256);
            final MutableString hashes = new MutableString(256);

            for(int k = 1; k < splits.length; k++) {

                final String split = splits[k];
                final int length = split.length() - patternLength;
                final int end = split.indexOf(endPattern);

                int i;

                for(i = 0; i < length; i++) {

                    if(split.charAt(i) == '>') break;
                }

                buffer.clear();

                for(int j = i + 1; j < end; j++) {

                    buffer.append(split.charAt(j));
                }

                hashes.append("'sha256-");
                hashes.append(Base64.getEncoder().encode(cspHasher.digest(buffer.toString().getBytes(StandardCharsets.UTF_8))));
                hashes.append("' ");
            }

            hashes.deleteLastCharUnsafe();
            hashes.append(';');

            return hashes.toString();
        }

        return null;
    }

    ///
}
