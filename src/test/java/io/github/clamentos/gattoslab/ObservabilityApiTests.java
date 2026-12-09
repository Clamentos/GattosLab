package io.github.clamentos.gattoslab;

///
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

///..
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.observability.logging.LoggerRoot;
import io.github.clamentos.gattoslab.security.components.AuthorizationAction;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpHeader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.Api;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

///..
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

///
class ObservabilityApiTests extends ApplicationTests {

    ///
    private static final ApplicationProperties applicationProperties = LoggerRoot.getInstance().getApplicationProperties();

    private static final Set<Path> OBSERVABILITY_MOCK_FILES = Set.of(

        Path.of(applicationProperties.getLogsFilePathTemplate().getParent().toString(), "logs_2026-12-05T17.log"),
        Path.of(applicationProperties.getLogsFilePathTemplate().getParent().toString(), "logs_2026-12-05T18.log")
    );

    ///..
    @BeforeAll
    static void startApplicationWait() {

        System.out.println("Waiting 20s for system observability...");
        GenericUtils.silentSleep(10000);

        try {

            Files.setLastModifiedTime(applicationProperties.getSslKeyStorePath(), FileTime.fromMillis(System.currentTimeMillis()));
            GenericUtils.silentSleep(10000);
        }

        catch(final IOException exc) {

            System.err.println(exc);
        }
    }

    ///
    @ParameterizedTest
    @MethodSource("authenticatedApiPaths")
    void apisRequireAuthentication(final Api api) throws Exception {

        final HttpResponse<byte[]> response = exchange(DASHBOARD_PORT, api.getPath(), HttpMethod.GET, Map.of());

        assertEquals(HttpStatus.SEE_OTHER.getCode(), response.statusCode(), api.name());
        assertEquals(ApplicationProperties.LOGIN_PATH, response.headers().firstValue("Location").orElse(null));
    }

    ///..
    @ParameterizedTest
    @MethodSource("malformedFiltersAreRejectedArgs")
    void malformedFiltersAreRejected(final Api api, final String filter) throws Exception {

        final String sessionId = login(TEST_PASSWORD);

        try {

            assertBadRequest(sessionId, api, filter);
        }

        finally {

            logout(sessionId);
        }
    }

    ///..
    @ParameterizedTest
    @MethodSource("testObservabilityFetchArguments")
    void testObservabilityFetch(final String filter, final Path fileDirectory, final Api api, final boolean compareContent) throws Exception {

        final String sessionId = login(TEST_PASSWORD);

        try {

            final Map<String, String> headers = new HashMap<>();

            headers.put("Cookie", ApplicationProperties.SESSION_COOKIE_NAME + sessionId);
            if(filter != null) headers.put("Filter", filter);

            final HttpResponse<byte[]> response = exchange(DASHBOARD_PORT, api.getPath(), HttpMethod.GET, headers);
            assertEquals(HttpStatus.OK.getCode(), response.statusCode());

            if(compareContent) assertArrayEquals(getObservabilityData(fileDirectory), response.body());
            else assertTrue(response.body().length > 0);

            checkDefaultHeaders(response);
        }

        finally {

            logout(sessionId);
        }
    }

    static Stream<Arguments> testObservabilityFetchArguments() {

        return Stream.of(

            Arguments.of(

                "1796486400000|1796497200000|||||",
                LoggerRoot.getInstance().getApplicationProperties().getLogsFilePathTemplate().getParent(),
                Api.GET_LOGS,
                true
            ),

            Arguments.of("1796486400000|1796497200000|10000", null, Api.GET_REQUEST_METRICS, false),
            Arguments.of("1796486400000|1796497200000|||||", null, Api.GET_CRAWL_METRICS, false),
            Arguments.of("1796540400000|1796558400000|10000", null, Api.GET_SYSTEM_METRICS, false),
            Arguments.of(null, null, Api.GET_SESSIONS, false)
        );
    }

    ///.
    private void assertBadRequest(final String sessionId, final Api api, final String filter) throws Exception {

        final Map<String, String> headers = new HashMap<>(sessionHeaders(sessionId));
        if(filter != null) headers.put(HttpHeader.FILTER.name(), filter);

        final HttpResponse<byte[]> response = exchange(DASHBOARD_PORT, api.getPath(), HttpMethod.GET, headers);

        assertEquals(HttpStatus.BAD_REQUEST.getCode(), response.statusCode(), api.name());
        checkDefaultHeaders(response);
    }

    ///..
    private byte[] getObservabilityData(final Path fileDirectory) throws IOException {

        final List<byte[]> data = new ArrayList<>();

        for(final Path file : Files.list(fileDirectory).filter(OBSERVABILITY_MOCK_FILES::contains).sorted().toList()) {

            data.add(Files.readAllBytes(file));
        }

        return concat(data.toArray(byte[][]::new));
    }

    ///.
    static Stream<Arguments> authenticatedApiPaths() {

        return Arrays.stream(Api.values())

            .filter(a -> a.getAuthorizationAction() != AuthorizationAction.ALLOW)
            .map(Arguments::of)
        ;
    }

    ///..
    static Stream<Arguments> malformedFiltersAreRejectedArgs() {

        final List<Arguments> args = new ArrayList<>();

        for(final Api api : Api.values()) {

            if(api.getAuthorizationAction() != AuthorizationAction.ALLOW && api != Api.GET_SESSIONS) {

                args.add(Arguments.of(api, null));
                args.add(Arguments.of(api, ""));
                args.add(Arguments.of(api, "0"));
                args.add(Arguments.of(api, "garbage"));
                args.add(Arguments.of(api, "|"));
                args.add(Arguments.of(api, "|||"));
                args.add(Arguments.of(api, "aaa|asd||"));
            }
        }

        args.add(Arguments.of(Api.GET_REQUEST_METRICS, "1796486400000|1796497200000|100"));
        args.add(Arguments.of(Api.GET_SYSTEM_METRICS, "1796486400000|1796497200000|100"));

        return args.stream();
    }

    ///
}
