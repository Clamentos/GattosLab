package io.github.clamentos.gattoslab.server.http.handling;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.configuration.components.HttpProxy;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.security.components.AuthorizationAction;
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
    private final Map<String, Map<String, StaticResource>> siteResourcesMappings;
    private final Map<String, StaticResource> dashboardResourcesMappings;

    ///..
    private final Map<String, Pair<HttpProxy, Void>> knownPublicDomains;

    ///
    public ResourceMappings(final ApplicationProperties applicationProperties) throws IOException, NoSuchAlgorithmException {

        final Logger logger = new Logger();
        this.siteResourcesMappings = new HashMap<>();

        final String siteDiskPathPrefix = applicationProperties.getSiteDiskBasedResourcesPathPrefix();
        final Map<Path, Set<String>> siteResources = applicationProperties.getSiteResources();
        final MessageDigest messageDigest = MessageDigest.getInstance("SHA-256");

        for(final Entry<Path, Set<String>> siteResourcesMapping : siteResources.entrySet()) {

            final Set<String> domains = siteResourcesMapping.getValue();

            final Map<String, StaticResource> mappings = this.generateSiteMappings(

                logger,
                messageDigest,
                siteResourcesMapping.getKey(),
                domains,
                siteDiskPathPrefix
            );

            for(final String domain : domains) {

                this.siteResourcesMappings.put(domain, mappings);
            }
        }

        this.dashboardResourcesMappings = this.generateDashboardMappings(logger, messageDigest, applicationProperties.getDashboardResourcesPath());
        this.knownPublicDomains = this.generateKnownPublicDomains(siteResources, applicationProperties.getHttpPublicProxyServers());
    }

    ///
    public Resource getSite(final String domain, final String path) {

        final Map<String, StaticResource> domainMappings = this.siteResourcesMappings.get(domain);
        if(domainMappings == null) return null;

        return domainMappings.get(path);
    }

    ///..
    public Resource getDashboard(final String path) {

        final Resource resource = this.dashboardResourcesMappings.get(path);
        if(resource != null) return resource;

        return Api.decode(path);
    }

    ///..
    public Pair<HttpProxy, Void> getPublicDomainInformation(final String domain) {

        return this.knownPublicDomains.get(domain);
    }

    ///.
    private Map<String, StaticResource> generateSiteMappings(

        final Logger logger,
        final MessageDigest messageDigest,
        final Path siteResources,
        final Set<String> domains,
        final String siteDiskBasedResourcesPathPrefix

    ) throws IOException {

        final Path[] sitePaths = this.walk(siteResources);
        final Map<String, StaticResource> mappings = HashMap.newHashMap(sitePaths.length + 2);

        long compressedSiteSize = 0;

        for(final Path prefixedPath : sitePaths) {

            final String path =

                File.separatorChar +
                prefixedPath.subpath(ApplicationProperties.RESOURCES_SUBPATH_INDEX, prefixedPath.getNameCount()).toString()
            ;

            final Path diskPath = path.contains(siteDiskBasedResourcesPathPrefix) ? prefixedPath : null;
            final byte[] compressedContent = diskPath == null ? this.compress(prefixedPath) : null;
            final MimeType mimeType = this.decodeMimeType(path, logger);
            final String cspHeaderValue = this.calculateCspHeader(mimeType, prefixedPath, messageDigest);

            mappings.put(path.replace('\\', '/'), new StaticResource(

                AuthorizationAction.ALLOW,
                mimeType,
                true,
                diskPath,
                cspHeaderValue,
                compressedContent
            ));

            if(compressedContent != null) compressedSiteSize += compressedContent.length;
        }

        final StaticResource homepage = mappings.get(ApplicationProperties.HOMEPAGE_PATH);

        mappings.put("", homepage);
        mappings.put("/", homepage);

        logger.info("Site " + siteResources + " size for domains: " + domains + ": " + GenericUtils.formatSize(compressedSiteSize));
        return mappings;
    }

    ///..
    private Map<String, StaticResource> generateDashboardMappings(

        final Logger logger,
        final MessageDigest messageDigest,
        final Path dashboardResources

    ) throws IOException {

        final Path[] dashboardPaths = this.walk(dashboardResources);
        final Map<String, StaticResource> mappings = HashMap.newHashMap(dashboardPaths.length + 2);

        long compressedSiteSize = 0;

        for(final Path prefixedPath : dashboardPaths) {

            final String path =

                File.separatorChar +
                prefixedPath.subpath(ApplicationProperties.RESOURCES_SUBPATH_INDEX, prefixedPath.getNameCount()).toString()
            ;

            final byte[] compressedContent = this.compress(prefixedPath);
            final MimeType mimeType = this.decodeMimeType(path, logger);
            final String cspHeaderValue = this.calculateCspHeader(mimeType, prefixedPath, messageDigest);

            final AuthorizationAction authorizationAction = path.contains(ApplicationProperties.LOGIN_PATH) ?

                AuthorizationAction.ALLOW :
                AuthorizationAction.REDIRECT
            ;

            mappings.put(path.replace('\\', '/'), new StaticResource(

                authorizationAction,
                mimeType,
                false,
                null,
                cspHeaderValue,
                compressedContent
            ));

            compressedSiteSize += compressedContent.length;
        }

        final StaticResource homepage = mappings.get(ApplicationProperties.HOMEPAGE_PATH);

        mappings.put("", homepage);
        mappings.put("/", homepage);

        logger.info("Dashboard size: " + GenericUtils.formatSize(compressedSiteSize));
        return mappings;
    }

    ///..
    private Map<String, Pair<HttpProxy, Void>> generateKnownPublicDomains(

        final Map<Path, Set<String>> siteResources,
        final Set<HttpProxy> httpPublicProxyServers
    ) {

        final Pair<HttpProxy, Void> publicResourcesConfig = new Pair<>(null, null);
        final Map<String, Pair<HttpProxy, Void>> mappings = new HashMap<>();

        for(final Set<String> domains : siteResources.values()) {

            for(final String domain : domains) {

                mappings.put(domain, publicResourcesConfig);
            }
        }

        for(final HttpProxy httpPublicProxyServer : httpPublicProxyServers) {

            mappings.put(httpPublicProxyServer.getDomain(), new Pair<>(httpPublicProxyServer, null));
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
    private String calculateCspHeader(final MimeType mimeType, final Path path, final MessageDigest messageDigest)
    throws IOException, IllegalArgumentException {

        String cspHeaderValue = null;

        if(mimeType == MimeType.HTML) {

            String cspScriptHashes = this.calculateCspHashes(path, "<script", "</script>", messageDigest);
            String cspStyleHashes = this.calculateCspHashes(path, "<style", "</style>", messageDigest);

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
    private String calculateCspHashes(final Path path, final String startPattern, final String endPattern, final MessageDigest messageDigest)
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
                hashes.append(Base64.getEncoder().encode(messageDigest.digest(buffer.toString().getBytes(StandardCharsets.UTF_8))));
                hashes.append("' ");
            }

            hashes.deleteLastCharsUnsafe(1);
            hashes.append(';');

            return hashes.toString();
        }

        return null;
    }

    ///
}
