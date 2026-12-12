package io.github.clamentos.gattoslab;

///
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

///..
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.server.components.SocketReader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;

///..
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

///
class MalformedRequestTests extends ApplicationTests {

    ///
    @ParameterizedTest
    @MethodSource("explicitRequests")
    void explicitRequestsAreHandledAsExpected(final String request, final int expectedStatus) throws Exception {

        final byte[] response = rawRequest(SITE_PORT, request.getBytes(StandardCharsets.ISO_8859_1));

        assertTrue(response.length > 0);
        assertEquals(expectedStatus, extractStatusCode(response));
    }

    ///..
    @Test
    void oversizedRequestIsRejected() throws Exception {

        final StringBuilder sb = new StringBuilder("GET /");

        sb.repeat('A', ApplicationProperties.MAX_HTTP_SERVER_REQUEST_SIZE << 1);
        sb.append(" HTTP/1.1\r\n" + TEST_HEADERS);

        try {

            assertEquals(HttpStatus.CONTENT_TOO_LARGE.getCode(), extractStatusCode(rawRequest(SITE_PORT, sb.toString().getBytes())));
        }

        catch(final IOException exc) {

            assertTrue(exc.getMessage() != null && exc.getMessage().contains("pipe"));
        }
    }

    ///..
    @Test
    void nullByteInPathIsRejected() throws Exception {

        final byte[] path = {'/', 'i', 'n', 'd', 'e', 'x', '.', 'h', 't', 'm', 0x00, '.', 't', 'x', 't'};
        final byte[] request = concat("GET ".getBytes(), path, (" HTTP/1.1\r\n" + TEST_HEADERS).getBytes());

        assertEquals(HttpStatus.NOT_FOUND.getCode(), extractStatusCode(rawRequest(SITE_PORT, request)));
    }

    ///..
    @Test
    void utf8BomInPathIsRejected() throws Exception {

        final byte[] bom = {(byte)0xEF, (byte)0xBB, (byte)0xBF};
        final byte[] request = concat("GET ".getBytes(), bom, ("/index.html HTTP/1.1\r\n" + TEST_HEADERS).getBytes());

        final int code = extractStatusCode(rawRequest(SITE_PORT, request));
        assertEquals(HttpStatus.BAD_REQUEST.getCode(), code);
    }

    ///..
    @Test
    void invalidUtf8SequenceIsRejected() throws Exception {

        final byte[] path = {'/', (byte)0xFF, (byte)0xFE, '.', 'h', 't', 'm', 'l'};
        final byte[] request = concat("GET ".getBytes(), path, (" HTTP/1.1\r\n" + TEST_HEADERS).getBytes());

        final int code = extractStatusCode(rawRequest(SITE_PORT, request));
        assertEquals(HttpStatus.NOT_FOUND.getCode(), code);
    }

    ///..
    @Test
    void crlfInjectionIntoResponseIsImpossible() throws Exception {

        final byte[] response = rawRequest(

            SITE_PORT,
            ("GET /index.html HTTP/1.1\r\nHost: " + HOST + ":" + SITE_PORT + "\r\nUser-Agent: evil\r\nSet-Cookie: hacked=true\r\n\r\n").getBytes()
        );

        assertEquals(HttpStatus.OK.getCode(), extractStatusCode(response));
        assertTrue(!new String(response, StandardCharsets.ISO_8859_1).contains("Set-Cookie: hacked=true"));
    }

    ///..
    @Test
    void pipelinedRequestsDoNotBreakTheServer() throws Exception {

        final String one = "GET /index.html HTTP/1.1\r\n" + TEST_HEADERS;
        final byte[] responses = rawRequest(SITE_PORT, (one + one + one).getBytes());

        assertTrue(responses.length > 0);

        final String status = "200 OK";
        final String responsesStr = new String(responses, StandardCharsets.ISO_8859_1);

        int count = 0;
        int index = responsesStr.indexOf(status);

        while(index != -1) {

            count++;
            index = responsesStr.indexOf(status, index + status.length());
        }

        assertEquals(1, count);
        checkResponsive();
    }

    ///..
    @Test
    void serverSurvivesSlowLoris() throws Exception {

        final Pattern pattern = Pattern.compile(": ");

        try(final Socket socket = new Socket()) {

            socket.connect(new InetSocketAddress(HOST, SITE_PORT), TIMEOUT_MS);
            socket.setSoTimeout(20000);

            final SocketReader reader = new SocketReader(socket.getInputStream(), new byte[1024], Long.MAX_VALUE);
            final String request = "GET /index.html HTTP/1.1\r\n" + TEST_HEADERS;

            for(final char c : request.toCharArray()) {

                socket.getOutputStream().write(c);
                socket.getOutputStream().flush();

                GenericUtils.silentSleep(20);
            }

            final ByteArrayOutputStream baos = new ByteArrayOutputStream();
            final MutableString line = new MutableString(256);
            int contentLength = 0;

            do {

                reader.readLine(line);
                final String str = line.toString();

                if(str.contains("Content-Length")) {

                    contentLength = Integer.parseInt(pattern.split(str)[1]);
                }

            } while(!line.isEmpty());

            reader.transferTo(baos, contentLength);
            assertTrue(baos.toByteArray().length > 0);
        }

        checkResponsive();
    }

    ///..
    @Test
    void serverSurvivesRapidConnections() throws Exception {

        final int numConnections = ApplicationProperties.MAX_SOCKETS_PER_CLIENT_IP * 2;

        for(int i = 0; i < numConnections; i++) {

            try(final Socket socket = new Socket()) {

                socket.connect(new InetSocketAddress(HOST, SITE_PORT), TIMEOUT_MS);
                socket.getOutputStream().write(("GET /index.html HTTP/1.1\r\n" + TEST_HEADERS).getBytes());
                socket.getOutputStream().flush();
            }
        }

        checkResponsive();
    }

    ///..
    @Test
    void serverSurvivesConcurrentValidAndMalformedRequests() throws Exception {

        final List<CompletableFuture<Boolean>> futures = new ArrayList<>();

        for(int i = 0; i < 5; i++) {

            futures.add(CompletableFuture.supplyAsync(() -> {

                try {

                    return exchange(SITE_PORT, ApplicationProperties.HOMEPAGE_PATH, HttpMethod.GET, Map.of()).statusCode() == HttpStatus.OK.getCode();
                }

                catch(final Exception _) {

                    return false;
                }
            }));

            futures.add(CompletableFuture.supplyAsync(() -> {

                try {

                    return extractStatusCode(rawRequest(SITE_PORT, "GARBAGE\r\n\r\n".getBytes())) == HttpStatus.BAD_REQUEST.getCode();
                }

                catch(final Exception _) {

                    return true;
                }
            }));
        }

        for(final CompletableFuture<Boolean> future : futures) {

            future.get(10, TimeUnit.SECONDS);
        }

        checkResponsive();
    }

    ///.
    static Stream<Arguments> explicitRequests() {

        return Stream.of(

            Arguments.of("GET /../../etc/passwd HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.NOT_FOUND.getCode()),
            Arguments.of("GET /..%2f..%2f..%2fetc%2fpasswd HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.NOT_FOUND.getCode()),
            Arguments.of("GET /admin/../index.html HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.NOT_FOUND.getCode()),
            Arguments.of("GET /index.html%00.txt HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.NOT_FOUND.getCode()),
            Arguments.of("GET /some/path/bad-string/index.html HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.NOT_FOUND.getCode()),
            Arguments.of("GET /index\u00e9.html HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.NOT_FOUND.getCode()),
            Arguments.of("GET /index\u2028.html HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.NOT_FOUND.getCode()),
            Arguments.of("GET /disk/unknown.png HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.NOT_FOUND.getCode()),

            Arguments.of("GET /index.html?test=equorhfb9qe987 HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.NOT_FOUND.getCode()),

            Arguments.of("POST /index.html HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.METHOD_NOT_ALLOWED.getCode()),
            Arguments.of("FOO /index.html HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.METHOD_NOT_ALLOWED.getCode()),
            Arguments.of("OPTIONS /index.html HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.NO_CONTENT.getCode()),
            Arguments.of("GET /index.html HTTP/9.9\r\n" + TEST_HEADERS, HttpStatus.HTTP_VERSION_NOT_SUPPORTED.getCode()),

            Arguments.of("GARBAGE\r\n\r\n", HttpStatus.BAD_REQUEST.getCode()),
            Arguments.of("\r\n", HttpStatus.BAD_REQUEST.getCode()),
            Arguments.of("GET /index.html HTTP/1.1 EXTRA PARTS\r\n" + TEST_HEADERS, HttpStatus.BAD_REQUEST.getCode()),
            Arguments.of("GET /index .html HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.BAD_REQUEST.getCode()),
            Arguments.of("GET /index.html HTTP/1.1\r\nUser-Agent Junit-Tests\r\n\r\n", HttpStatus.BAD_REQUEST.getCode()),

            Arguments.of("POST /index.html HTTP/1.1\r\n" + TEST_HEADERS, HttpStatus.METHOD_NOT_ALLOWED.getCode())
        );
    }

    ///
}
