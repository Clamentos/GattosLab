package io.github.clamentos.gattoslab;

///
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

///..
import com.sun.net.httpserver.HttpServer;

///..
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Random;

///..
import org.junit.jupiter.api.Test;

///
class ProxyTunnelTest extends ApplicationTests {

    ///
    @Test
    void privateHttpProxyForwardsAuthenticatedRequests() throws Exception {

        HttpServer destination = null;

        try {

            destination = HttpServer.create(new InetSocketAddress(HOST, 18099), 0);

            destination.createContext("/hello", exchange -> {

                final byte[] body = "proxied-ok".getBytes(StandardCharsets.ISO_8859_1);
                exchange.getResponseHeaders().add("Content-Type", "text/plain");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });

            destination.start();
            final String sessionId = login(TEST_PASSWORD);

            try {

                final Map<String, String> headers = sessionHeaders(sessionId);
                headers.put("Host", HOST + ":" + 18082);

                final HttpResponse<byte[]> response = exchange(DASHBOARD_PORT, "/hello", HttpMethod.GET, headers);

                assertEquals(HttpStatus.OK.getCode(), response.statusCode());
                assertEquals("proxied-ok", new String(response.body(), StandardCharsets.ISO_8859_1));
                assertEquals("text/plain", response.headers().firstValue("Content-Type").orElse(null));
            }

            finally {

                logout(sessionId);
            }
        }

        finally {

            if(destination != null) destination.stop(4);
        }
    }

    ///..
    @Test
    void privateHttpProxyBlocksUnauthenticatedRequests() throws Exception {

        HttpServer destination = null;

        try {

            destination = HttpServer.create(new InetSocketAddress(HOST, 18099), 0);

            destination.createContext("/hello", exchange -> {

                final byte[] body = "proxied-ok".getBytes(StandardCharsets.ISO_8859_1);
                exchange.getResponseHeaders().add("Content-Type", "text/plain");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });

            destination.start();
            final HttpResponse<byte[]> response = exchange(DASHBOARD_PORT, "/hello", HttpMethod.GET, Map.of("Host", HOST + ":" + 18082));

            assertEquals(HttpStatus.SEE_OTHER.getCode(), response.statusCode());
            assertEquals(ApplicationProperties.LOGIN_PATH, response.headers().firstValue("Location").orElse(null));
        }

        finally {

            if(destination != null) destination.stop(4);
        }
    }

    ///..
    @Test
    void tcpTunnelForwardsBytes() throws Exception {

        final Random random = new Random();
        final byte[] data = new byte[random.nextInt(65536)];

        random.nextBytes(data);

        GenericUtils.spawnVirtualThread("tcp-proxy-mock-acceptor", () -> {

            try(final ServerSocket ss = new ServerSocket(18098, 32, InetAddress.ofLiteral(HOST))) {

                final Socket s = ss.accept();

                GenericUtils.spawnVirtualThread("tcp-proxy-mock-worker", () -> {

                    try(s) {

                        final byte[] dataToEcho = s.getInputStream().readNBytes(data.length);
                        s.getOutputStream().write(dataToEcho);
                    }

                    catch(final IOException exc) {

                        fail(exc);
                    }
                });
            }

            catch(final IOException exc) {

                fail(exc);
            }
        });

        try(final Socket s = new Socket(InetAddress.ofLiteral(HOST), 18083)) {

            s.getOutputStream().write(data);
            final byte[] echoedData = s.getInputStream().readNBytes(data.length);

            assertArrayEquals(data, echoedData);
        }
    }

    ///
}
