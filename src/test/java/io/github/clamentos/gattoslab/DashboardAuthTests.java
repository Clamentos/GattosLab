package io.github.clamentos.gattoslab;

///
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

///..
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.security.components.AuthorizationAction;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.Api;

///..
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

///..
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

///
class DashboardAuthTests extends ApplicationTests {

    ///
    @Test
    void loginWithWrongPasswordIsRejected() throws Exception {

        final HttpResponse<byte[]> response = exchange(

            DASHBOARD_PORT,
            Api.LOGIN.getPath(),
            HttpMethod.POST,
            Map.of("Authorization", TEST_PASSWORD + "-wrong")
        );

        assertEquals(HttpStatus.UNAUTHORIZED.getCode(), response.statusCode());

        assertTrue(response.headers().firstValue("Set-Cookie").isEmpty());
        assertEquals("close", response.headers().firstValue("Connection").orElse(null));
        checkDefaultHeaders(response);
    }

    ///..
    @Test
    void loginEmitsSessionCookie() throws Exception {

        final String sessionId = login(TEST_PASSWORD);

        try {

            assertTrue(!sessionId.isEmpty());
        }

        finally {

            logout(sessionId);
        }
    }

    ///..
    @ParameterizedTest
    @MethodSource("dashboardPaths")
    void pagesNotLoggedIn(final String path, final AuthorizationAction action) throws Exception {

        final HttpResponse<byte[]> response = exchange(DASHBOARD_PORT, path, HttpMethod.GET, Map.of());

        if(action == AuthorizationAction.REDIRECT) {

            assertEquals(HttpStatus.SEE_OTHER.getCode(), response.statusCode());
            assertEquals(ApplicationProperties.LOGIN_PATH, response.headers().firstValue("Location").orElse(null));
        }

        else {

            assertEquals(HttpStatus.OK.getCode(), response.statusCode());
        }

        checkDefaultHeadersForContent(response);

        assertEquals(

            "timeout=" + ApplicationProperties.HTTP_SERVER_KEEP_ALIVE_DURATION.toSeconds(),
            response.headers().firstValue("Keep-Alive").orElse(null)
        );
    }

    ///..
    @ParameterizedTest
    @MethodSource("dashboardPaths")
    void pagesLoggedIn(final String path, final AuthorizationAction ignore) throws Exception {

        final String sessionId = login(TEST_PASSWORD);

        try {

            assertTrue(!sessionId.isEmpty());
            final HttpResponse<byte[]> response = exchange(DASHBOARD_PORT, path, HttpMethod.GET, sessionHeaders(sessionId));

            assertEquals(HttpStatus.OK.getCode(), response.statusCode());
            assertFalse(response.headers().firstValue("Date").isEmpty());
            assertEquals("gzip", response.headers().firstValue("Content-Encoding").orElse(null));
            assertEquals("no-cache", response.headers().firstValue("Cache-Control").orElse(null));
            assertEquals("SAMEORIGIN", response.headers().firstValue("X-Frame-Options").orElse(null));
            assertEquals("nosniff", response.headers().firstValue("X-Content-Type-Options").orElse(null));
            assertEquals("max-age=63072000; includeSubDomains", response.headers().firstValue("Strict-Transport-Security").orElse(null));
            assertEquals("keep-alive", response.headers().firstValue("Connection").orElse(null));

            assertEquals(

                "timeout=" + ApplicationProperties.HTTP_SERVER_KEEP_ALIVE_DURATION.toSeconds(),
                response.headers().firstValue("Keep-Alive").orElse(null)
            );
        }

        finally {

            logout(sessionId);
        }
    }

    ///..
    @Test
    void forgedSessionCookieIsRejected() throws Exception {

        final HttpResponse<byte[]> response = exchange(

            DASHBOARD_PORT,
            Api.GET_SESSIONS.getPath(),
            HttpMethod.GET,
            Map.of("Cookie", ApplicationProperties.SESSION_COOKIE_NAME + "forged-session-id")
        );

        assertEquals(HttpStatus.SEE_OTHER.getCode(), response.statusCode());
        assertFalse(response.headers().firstValue("Date").isEmpty());
        assertEquals(ApplicationProperties.LOGIN_PATH, response.headers().firstValue("Location").orElse(null));
        checkDefaultHeaders(response);

        assertEquals(

            "timeout=" + ApplicationProperties.HTTP_SERVER_KEEP_ALIVE_DURATION.toSeconds(),
            response.headers().firstValue("Keep-Alive").orElse(null)
        );
    }

    ///..
    @Test
    void sessionLimitIsEnforced() throws Exception {

        final List<String> sessions = new ArrayList<>();
        boolean refused = false;

        try {

            for(int i = 0; i <= ApplicationProperties.MAX_SESSIONS + 1; i++) {

                final HttpResponse<byte[]> response = exchange(

                    DASHBOARD_PORT,
                    Api.LOGIN.getPath(),
                    HttpMethod.POST,
                    Map.of("Authorization", TEST_PASSWORD)
                );

                if(response.statusCode() == HttpStatus.OK.getCode()) {

                    sessions.add(extractSessionId(response.headers().firstValue("Set-Cookie").orElseThrow()));
                }

                else {

                    refused = true;
                    break;
                }
            }

            assertTrue(refused);
            assertEquals(ApplicationProperties.MAX_SESSIONS, sessions.size());
        }

        finally {

            for(final String sessionId : sessions) {

                logout(sessionId);
            }
        }
    }

    ///.
    static Stream<Arguments> dashboardPaths() {

        return Application.exposeResourceMappingsForTests()

            .getDashboardResourcesMappings()
            .entrySet()
            .stream()
            .map(entry -> Arguments.of(entry.getKey(), entry.getValue().getAuthorizationAction()))
        ;
    }

    ///
}
