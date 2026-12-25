package io.github.clamentos.gattoslab.configuration;

///
import io.github.clamentos.gattoslab.configuration.components.HttpProxy;
import io.github.clamentos.gattoslab.configuration.components.RawProxy;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpHeader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

///..
import lombok.Getter;

///
@Getter

///
public final class ApplicationProperties {

    ///
    public static final char ILLEGAL_CHAR_REPLACEMENT = '\u0000';
    public static final char NEW_LINE_REPLACEMENT = '\u0001';
    public static final char CARRIAGE_RETURN_REPLACEMENT = '\u0002';
    public static final char FIELD_SEPARATOR = '|';
    public static final char ARRAY_SEPARATOR = ',';
    public static final char KEY_VALUE_SEPARATOR = '@';
    public static final char LOG_SQUASH_COUNTS_CHAR = '#';
    public static final String FINGERPRINT_SEPARATOR = " >> ";

    ///..
    public static final Duration ACCEPTORS_SHUTDOWN_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration CONNECTIONS_TRACKER_SHUTDOWN_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration LOGGER_SHUTDOWN_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration SCHEDULER_SHUTDOWN_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration MAX_SCHEDULER_SHUTDOWN_TIMEOUT = Duration.ofSeconds(10);

    ///..
    public static final Duration LOG_SIPHON_DRAIN_TASK_POLL_PERIOD = Duration.ofSeconds(5);
    public static final Duration SCHEDULER_POLL_PERIOD = Duration.ofMillis(50);
    public static final Duration SOCKET_SWEEPER_POLL_PERIOD = Duration.ofSeconds(5);

    ///..
    public static final Duration SOCKET_LINGER_DURATION = Duration.ofSeconds(1);
    public static final Duration HTTP_SERVER_KEEP_ALIVE_DURATION = Duration.ofMinutes(2);
    public static final Duration HTTP_SERVER_PRELIMINARY_READ_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration IO_BUFFER_POOL_DURATION = Duration.ofMinutes(20);

    ///..
    public static final Duration RATE_LIMIT_BLOCK_DURATION = Duration.ofMinutes(1);
    public static final Duration SESSION_DURATION = Duration.ofHours(1);
    public static final Duration LOGIN_FAILURE_PAUSE_DURATION = Duration.ofMillis(500);

    ///..
    public static final String SESSION_COOKIE_NAME = "GattosLabSessionId=";
    public static final String HOMEPAGE_PATH = "/index.html";
    public static final String LOGIN_PATH = "/login.html";

    ///..
    public static final String UNKNOWN_LOGGER_PLACEHOLDER = "UNKNOWN_LOGGER";

    ///..
    public static final int MAX_OBSERVABILITY_POLL_ATTEMPTS = 1000;

    ///..
    public static final int LOG_SIPHON_CAPACITY = 1024;
    public static final int REQUEST_METRICS_SIPHON_CAPACITY = 4096;

    ///..
    public static final int MAX_SESSIONS = 4;
    public static final int SESSION_ID_SIZE = 40;
    public static final int MAX_OBSERVABILITY_CHART_LENGTH = 8192;

    ///..
    public static final int SERVER_SOCKET_ACCEPT_QUEUE_SIZE = 1024;
    public static final int MAX_CLIENT_SOCKETS = 8192;
    public static final int MAX_SOCKETS_PER_CLIENT_IP = 128;

    ///..
    public static final int DEFAULT_STREAM_WRITER_BUFFER_SIZE = 8192;
    public static final int HTTP_SERVER_INPUT_BUFFER_SIZE = 4096;
    public static final int HTTP_SERVER_OUTPUT_BUFFER_SIZE = 65536;
    public static final int HTTP_PROXY_INPUT_BUFFER_SIZE = 4096;
    public static final int HTTP_PROXY_OUTPUT_BUFFER_SIZE = 8192;
    public static final int TCP_PROXY_IO_BUFFERS_SIZE = 8192;

    ///..
    public static final int MAX_HTTP_SERVER_REQUEST_SIZE = 65536;
    public static final int MAX_HTTP_PROXY_RESPONSE_SIZE = 262_144;

    ///..
    public static final boolean SOCKET_TCP_NO_DELAY = true;

    ///..
    public static final Map<HttpHeader, String> LOGIN_REDIRECT_HEADERS = Map.of(HttpHeader.LOCATION, LOGIN_PATH);
    public static final Map<HttpHeader, String> CLEAR_SITE_DATA_HEADERS = Map.of(HttpHeader.CLEAR_SITE_DATA, "cookies");
    public static final Map<HttpHeader, String> GZIP_HEADER = Map.of(HttpHeader.CONTENT_ENCODING, "gzip");
    public static final Map<HttpHeader, String> TRANSFER_CHUNKED_HEADER = Map.of(HttpHeader.TRANSFER_ENCODING, "chunked");
    public static final Map<HttpHeader, String> CLOSE_CONNECTION_HEADER = Map.of(HttpHeader.CONNECTION, "close");
    public static final Map<HttpHeader, String> NO_LENGTH_HEADER = Map.of(HttpHeader.CONTENT_LENGTH, "0");

    public static final Map<HttpHeader, String> KEEP_ALIVE_HEADERS = Map.of(

        HttpHeader.CONNECTION, "keep-alive",
        HttpHeader.KEEP_ALIVE, "timeout=" + HTTP_SERVER_KEEP_ALIVE_DURATION.toSeconds()
    );

    public static final Map<HttpHeader, String> RETRY_AFTER_HEADERS = Map.of(

        HttpHeader.RETRY_AFTER,
        Long.toString(RATE_LIMIT_BLOCK_DURATION.toSeconds())
    );

    public static final Map<HttpHeader, String> EXTRA_HEADERS = Map.of(

        HttpHeader.CACHE_CONTROL, "no-cache",
        HttpHeader.CONTENT_SECURITY_POLICY, "default-src 'none'",
        HttpHeader.STRICT_TRANSPORT_SECURITY, "max-age=63072000; includeSubDomains",
        HttpHeader.X_FRAME_OPTIONS, "SAMEORIGIN",
        HttpHeader.X_CONTENT_TYPE_OPTIONS, "nosniff"
    );

    public static final Map<HttpHeader, String> GZIP_CACHE_HEADERS = Map.of(

        HttpHeader.CONTENT_ENCODING, "gzip",
        HttpHeader.CACHE_CONTROL, "max-age=" + Duration.ofDays(7).toSeconds() + ", public"
    );

    public static final Map<HttpHeader, String> GZIP_DOWNLOAD_HEADERS = Map.of(

        HttpHeader.CONTENT_ENCODING, "gzip",
        HttpHeader.CONTENT_DISPOSITION, "attachment"
    );

    public static final Map<HttpHeader, String> CORS_HEADERS = Map.of(

        HttpHeader.ACCESS_CONTROL_ALLOW_METHODS, Arrays.stream(HttpMethod.values()).map(HttpMethod::name).collect(Collectors.joining(", ")),
        HttpHeader.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true",
        HttpHeader.ACCESS_CONTROL_MAX_AGE, Long.toString(Duration.ofDays(1).toSeconds()),
        HttpHeader.VARY, "Origin"
    );

    ///.
    private final Path sslKeyStorePath;
    private final String sslKeyStorePassword;

    ///..
    private final Set<Pair<String, Integer>> publicServers;
    private final Map<Path, Set<String>> publicResources;
    private final Set<String> publicAllowedOrigins;

    ///..
    private final Set<Pair<String, Integer>> privateServers;
    private final Map<Path, Set<String>> privateResources;
    private final Set<String> privateApiDomains;
    private final Set<String> privateAllowedOrigins;
    private final String loginPasswordHash;
    private final String cookieProperties;

    ///..
    private final Set<HttpProxy> httpPublicProxyServers;
    private final Set<HttpProxy> httpPrivateProxyServers;
    private final Set<RawProxy> tcpServers;

    ///..
    private final int rateLimitAmount;
    private final Set<String> illegalPathContains;
    private final Path logsFilePathTemplate;
    private final Path requestMetricsFilePathTemplate;
    private final Path systemMetricsFilePathTemplate;
    private final Path ipv4BlocklistPath;
    private final Path ipv6BlocklistPath;

    ///..
    private final int resourcesSubpathIndex;
    private final String diskBasedResourcesPathPrefix;
    private final String downloadBasedResourcesPathPrefix;
    private final Duration observabilityRetention;

    ///..
    private final String rateLimitReplenishCron;
    private final String squashingLoggerLogCron;
    private final String sessionServiceMaintenanceCron;
    private final String systemMetricsPollCron;
    private final String requestMetricsDrainPoll;
    private final String observabilityRetentionCron;
    private final String serverRegenerationCron;
    private final String blocklistGenerationCron;

    ///..
    private final Map<Path, Path> buildResourceMappings;

    ///
    public ApplicationProperties(final boolean isBuilding) throws IOException, IllegalArgumentException {

        final Properties properties = new Properties();

        try(final InputStream propertiesFile = Files.newInputStream(Path.of(System.getenv("PROFILE_PATH")), StandardOpenOption.READ)) {

            properties.load(propertiesFile);
        }

        this.sslKeyStorePath = Path.of(this.resolveProperty(properties, "sslKeyStorePath", String.class, false));
        this.sslKeyStorePassword = this.resolveProperty(properties, "sslKeyStorePassword", String.class, false);

        this.publicServers = this.parseServers(this.resolveProperty(properties, "publicServers", String.class, false));
        this.publicResources = this.parseResources(this.resolveProperty(properties, "publicResources", String.class, false));
        this.publicAllowedOrigins = this.parseSet(this.resolveProperty(properties, "publicAllowedOrigins", String.class, false));

        this.privateServers = this.parseServers(this.resolveProperty(properties, "privateServers", String.class, false));
        this.privateResources = this.parseResources(this.resolveProperty(properties, "privateResources", String.class, false));
        this.privateApiDomains = this.parseSet(this.resolveProperty(properties, "privateApiDomains", String.class, false));
        this.privateAllowedOrigins = this.parseSet(this.resolveProperty(properties, "privateAllowedOrigins", String.class, false));
        this.loginPasswordHash = this.resolveProperty(properties, "loginPasswordHash", String.class, false);
        this.cookieProperties = this.resolveProperty(properties, "cookieProperties", String.class, false);

        this.httpPublicProxyServers = this.parsePublicHttpProxies(this.resolveProperty(properties, "httpPublicProxyServers", String.class, true));
        this.httpPrivateProxyServers = this.parsePrivateHttpProxies(this.resolveProperty(properties, "httpPrivateProxyServers", String.class, true));
        this.tcpServers = this.parseTcpProxies(this.resolveProperty(properties, "tcpServers", String.class, true));

        this.rateLimitAmount = this.resolveProperty(properties, "rateLimitAmount", Integer.class, false);
        if(this.rateLimitAmount <= 0) throw new IllegalArgumentException("Rate limit amount must be greater than 0");

        this.illegalPathContains = this.parseSet(this.resolveProperty(properties, "illegalPathContains", String.class, true));
        this.logsFilePathTemplate = Path.of(this.resolveProperty(properties, "logsFilePathTemplate", String.class, false));
        this.requestMetricsFilePathTemplate = Path.of(this.resolveProperty(properties, "requestMetricsFilePathTemplate", String.class, false));
        this.systemMetricsFilePathTemplate = Path.of(this.resolveProperty(properties, "systemMetricsFilePathTemplate", String.class, false));
        this.ipv4BlocklistPath = Path.of(this.resolveProperty(properties, "ipv4BlocklistPath", String.class, false));
        this.ipv6BlocklistPath = Path.of(this.resolveProperty(properties, "ipv6BlocklistPath", String.class, false));

        this.resourcesSubpathIndex = this.resolveProperty(properties, "resourcesSubpathIndex", Integer.class, false);
        if(this.resourcesSubpathIndex < 0) throw new IllegalArgumentException("Resources subpath index must be positive");

        this.diskBasedResourcesPathPrefix = this.resolveProperty(properties, "diskBasedResourcesPathPrefix", String.class, true);
        this.downloadBasedResourcesPathPrefix = this.resolveProperty(properties, "downloadBasedResourcesPathPrefix", String.class, true);

        final int observabilityRetentionDays = this.resolveProperty(properties, "observabilityRetentionDays", Integer.class, false);
        if(observabilityRetentionDays <= 0) throw new IllegalArgumentException("Observability retention days must be greater than 0");
        this.observabilityRetention = Duration.ofDays(observabilityRetentionDays);

        this.rateLimitReplenishCron = this.resolveProperty(properties, "rateLimitReplenishCron", String.class, false);
        this.squashingLoggerLogCron = this.resolveProperty(properties, "squashingLoggerLogCron", String.class, false);
        this.sessionServiceMaintenanceCron = this.resolveProperty(properties, "sessionServiceMaintenanceCron", String.class, false);
        this.systemMetricsPollCron = this.resolveProperty(properties, "systemMetricsPollCron", String.class, false);
        this.requestMetricsDrainPoll = this.resolveProperty(properties, "requestMetricsDrainPoll", String.class, false);
        this.observabilityRetentionCron = this.resolveProperty(properties, "observabilityRetentionCron", String.class, false);
        this.serverRegenerationCron = this.resolveProperty(properties, "serverRegenerationCron", String.class, false);
        this.blocklistGenerationCron = this.resolveProperty(properties, "blocklistGenerationCron", String.class, false);

        if(isBuilding) {

            this.buildResourceMappings = new HashMap<>();

            for(final String mapping : this.parseSet(this.resolveProperty(properties, "buildResourceMappings", String.class, false))) {

                final List<String> keyValue = GenericUtils.fastSplit(mapping, FIELD_SEPARATOR);
                this.buildResourceMappings.put(Path.of(keyValue.get(0)), Path.of(keyValue.get(1)));
            }
        }

        else {

            this.buildResourceMappings = null;
        }
    }

    ///
    private <T> T resolveProperty(final Properties properties, final String propertyName, final Class<T> clazz, final boolean isEmptyLegal)
    throws ClassCastException, IOException, IllegalArgumentException {

        String propertyValue = properties.getProperty(propertyName);

        this.validateProperty(propertyValue, propertyName, isEmptyLegal);
        if(propertyValue.isEmpty()) return this.cast(null, clazz, true);

        if(propertyValue.charAt(0) == '$') {

            propertyValue = Files.readString(Path.of(System.getenv("CREDENTIALS_DIRECTORY"), propertyValue.substring(1)));
            this.validateProperty(propertyValue, propertyName, isEmptyLegal);
        }

        return this.cast(propertyValue, clazz, false);
    }

    ///..
    private void validateProperty(final String propertyValue, final String propertyName, final boolean isEmptyLegal) throws IllegalArgumentException {

        if(propertyValue == null) throw new IllegalArgumentException("The property '" + propertyName + "' must be defined");
        if(!isEmptyLegal && propertyValue.isEmpty()) throw new IllegalArgumentException("The property '" + propertyName + "' cannot be empty");
    }

    ///..
    private Set<Pair<String, Integer>> parseServers(final String data) throws IllegalArgumentException {

        if(data == null || data.isEmpty()) throw new IllegalArgumentException("Must define at least 1 public and 1 private servers");

        final List<String> splits = GenericUtils.fastSplit(data, ARRAY_SEPARATOR);
        final int length = splits.size();
        final Set<Pair<String, Integer>> addresses = HashSet.newHashSet(length);

        for(int i = 0; i < length; i++) {

            final List<String> components = GenericUtils.fastSplit(splits.get(i), FIELD_SEPARATOR);
            if(components.size() != 2) throw new IllegalArgumentException("A server must be composed of an IP and port");

            addresses.add(new Pair<>(components.get(0), this.parseAndValidatePort(components.get(1))));
        }

        return addresses;
    }

    ///..
    private Set<HttpProxy> parsePublicHttpProxies(final String data) throws IllegalArgumentException {

        if(data == null || data.isEmpty()) return Set.of();

        final List<String> splits = GenericUtils.fastSplit(data, ARRAY_SEPARATOR);
        final int length = splits.size();
        final Set<HttpProxy> proxies = HashSet.newHashSet(length);
        final int pollMillis = (int)ApplicationProperties.SOCKET_SWEEPER_POLL_PERIOD.toMillis();

        for(int i = 0; i < length; i++) {

            final List<String> components = GenericUtils.fastSplit(splits.get(i), FIELD_SEPARATOR);
            if(components.size() != 4) throw new IllegalArgumentException("Public HTTP proxies must have 4 components");

            final int keepAliveDuration = Integer.parseInt(components.get(3));
            if(keepAliveDuration < 0) throw new IllegalArgumentException("Public HTTP proxy keep alive duration cannot be negative");

            proxies.add(new HttpProxy(

                new Pair<>(components.get(1), this.parseAndValidatePort(components.get(2))),
                keepAliveDuration / pollMillis,
                components.get(0)
            ));
        }

        return proxies;
    }

    ///..
    private Set<HttpProxy> parsePrivateHttpProxies(final String data) throws IllegalArgumentException {

        if(data == null || data.isEmpty()) return Set.of();

        final List<String> splits = GenericUtils.fastSplit(data, ARRAY_SEPARATOR);
        final int length = splits.size();
        final Set<HttpProxy> proxies = HashSet.newHashSet(length);
        final int pollMillis = (int)ApplicationProperties.SOCKET_SWEEPER_POLL_PERIOD.toMillis();

        for(int i = 0; i < length; i++) {

            final List<String> components = GenericUtils.fastSplit(splits.get(i), FIELD_SEPARATOR);
            if(components.size() != 5) throw new IllegalArgumentException("Private HTTP proxies must have 5 components");

            final int keepAliveDuration = Integer.parseInt(components.get(3));
            if(keepAliveDuration < 0) throw new IllegalArgumentException("Private HTTP proxy keep alive duration cannot be negative");

            proxies.add(new HttpProxy(

                new Pair<>(components.get(1), this.parseAndValidatePort(components.get(2))),
                keepAliveDuration / pollMillis,
                components.get(0),
                Boolean.parseBoolean(components.get(4))
            ));
        }

        return proxies;
    }

    ///..
    private Set<RawProxy> parseTcpProxies(final String data) throws IllegalArgumentException {

        if(data == null || data.isEmpty()) return Set.of();

        final List<String> splits = GenericUtils.fastSplit(data, ARRAY_SEPARATOR);
        final int length = splits.size();
        final Set<RawProxy> proxies = HashSet.newHashSet(length);
        final int pollMillis = (int)ApplicationProperties.SOCKET_SWEEPER_POLL_PERIOD.toMillis();

        for(int i = 0; i < length; i++) {

            final List<String> components = GenericUtils.fastSplit(splits.get(i), FIELD_SEPARATOR);
            if(components.size() != 6) throw new IllegalArgumentException("TCP proxies must have 6 components");

            final int keepAliveDuration = Integer.parseInt(components.get(4));
            if(keepAliveDuration < 0) throw new IllegalArgumentException("TCP proxy keep alive duration cannot be negative");

            proxies.add(new RawProxy(

                new Pair<>(components.get(0), this.parseAndValidatePort(components.get(1))),
                new Pair<>(components.get(2), this.parseAndValidatePort(components.get(3))),
                Boolean.parseBoolean(components.get(5)),
                keepAliveDuration / pollMillis
            ));
        }

        return proxies;
    }

    ///..
    private int parseAndValidatePort(final String value) throws IllegalArgumentException {

        final int port = Integer.parseInt(value);
        if(port < 0 || port > 65535) throw new IllegalArgumentException("Invalid port number " + port);

        return port;
    }

    ///..
    private Set<String> parseSet(final String data) {

        if(data == null || data.isEmpty()) return Set.of();
        return GenericUtils.fastSplit(data, ARRAY_SEPARATOR).stream().collect(Collectors.toSet());
    }

    ///..
    private Map<Path, Set<String>> parseResources(final String data) throws IllegalArgumentException {

        if(data == null || data.isEmpty()) throw new IllegalArgumentException("Must define at least 1 site resource");

        final List<String> splits = GenericUtils.fastSplit(data, ARRAY_SEPARATOR);
        final int length = splits.size();
        final Map<Path, Set<String>> map = HashMap.newHashMap(length);

        for(int i = 0; i < length; i++) {

            final List<String> components = GenericUtils.fastSplit(splits.get(i), FIELD_SEPARATOR);
            if(components.size() != 2) throw new IllegalArgumentException("Site resources must be composed of domain and paths pairs");

            map.computeIfAbsent(Path.of(components.get(0)), _ -> new HashSet<>()).add(components.get(1));
        }

        return map;
    }

    ///..
    private <T> T cast(final String value, final Class<T> clazz, final boolean isDefault) throws ClassCastException, IllegalArgumentException {

        if(isDefault) {

            if(clazz == String.class) return clazz.cast("");
            if(clazz == Integer.class) return clazz.cast(0);
        }

        if(clazz == String.class) return clazz.cast(value);
        if(clazz == Integer.class) return clazz.cast(Integer.parseInt(value));

        throw new IllegalArgumentException("Unsupported property type '" + clazz + "'");
    }

    ///
}
