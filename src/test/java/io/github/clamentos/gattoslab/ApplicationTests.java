package io.github.clamentos.gattoslab;

///
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

///..
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.Api;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpClient.Version;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

///..
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;

///
public abstract class ApplicationTests {

    ///
    protected static final String HOST = "127.0.0.1";
    protected static final int SITE_PORT = 18080;
    protected static final int DASHBOARD_PORT = 18081;
    protected static final int TIMEOUT_MS = 5000;
    protected static final String TEST_PASSWORD = "password";
    protected static final String TEST_HEADERS = "Host: " + HOST + ":" + SITE_PORT + "\r\nUser-Agent: Junit-Tests\r\n\r\n";

    ///..
    protected static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()

        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NEVER)
        .version(Version.HTTP_1_1)
        .build()
    ;

    ///.
    private static final Pattern CHUNKED_REGEX = Pattern.compile("[;\\s]");

    ///
    @BeforeAll
    static void startApplication() {

        try {

            Application.start();
        }

        catch(final Exception exc) {

            throw new IllegalStateException("Could not start the application under test", exc);
        }

        waitForReady(SITE_PORT, "GET /index.html HTTP/1.1\r\nHost: " + HOST + ":" + SITE_PORT + "\r\n\r\n");
        waitForReady(DASHBOARD_PORT, "GET /login.html HTTP/1.1\r\nHost: " + HOST + ":" + DASHBOARD_PORT + "\r\n\r\n");
    }

    ///..
    @AfterAll
    static void stopApplication() {

        Application.exposeShutdownHookForTests().run();
    }

    ///
    protected static HttpResponse<byte[]> exchange(final int port, final String path, final HttpMethod method, final Map<String, String> headers)
    throws Exception {

        final HttpRequest.Builder builder = HttpRequest

            .newBuilder()
            .uri(URI.create("http://" + HOST + ":" + port + path))
            .method(method.name(), HttpRequest.BodyPublishers.noBody())
            .timeout(Duration.ofSeconds(10))
        ;

        builder.setHeader("Host", HOST + ":" + port);
        builder.setHeader("User-Agent", "Junit-Tests");
        headers.forEach(builder::setHeader);

        return HTTP_CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    ///..
    protected static byte[] rawRequest(final int port, final byte[] requestBytes) throws IOException {

        try(final Socket socket = new Socket()) {

            socket.connect(new InetSocketAddress(HOST, port), TIMEOUT_MS);
            socket.setSoTimeout(TIMEOUT_MS);
            socket.setTcpNoDelay(true);

            final OutputStream out = socket.getOutputStream();

            out.write(requestBytes);
            out.flush();

            return readFullResponse(socket.getInputStream());
        }
    }

    ///..
    protected static byte[] readFullResponse(final InputStream inputStream) throws IOException {

        final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        int a = -1;
        int b = -1;
        int c = -1;
        int d = -1;
        int headerSize = 0;

        while(true) {

            final int byteRead = inputStream.read();
            if(byteRead == -1) break;

            buffer.write(byteRead);
            headerSize++;

            d = c;
            c = b;
            b = a;
            a = byteRead;

            if(a == '\n' && b == '\r' && c == '\n' && d == '\r') break;
            if(headerSize > 65536) throw new IOException("Response headers too large");
        }

        final String head = new String(buffer.toByteArray(), 0, headerSize, StandardCharsets.ISO_8859_1).toLowerCase();
        final int contentLength = parseContentLength(head);

        if(contentLength > 0) readExactly(inputStream, buffer, contentLength);
        else if(head.contains("transfer-encoding: chunked")) readChunkedBody(inputStream, buffer);

        return buffer.toByteArray();
    }

    ///..
    protected static int extractStatusCode(final byte[] response) {

        final String statusLine = new String(response, 0, Math.min(response.length, 256), StandardCharsets.ISO_8859_1);
        return Integer.parseInt(statusLine.split(" ")[1]);
    }

    ///..
    protected static String login(final String password) throws Exception {

        final HttpResponse<byte[]> response = exchange(

            DASHBOARD_PORT,
            Api.LOGIN.getPath(),
            HttpMethod.POST,
            Map.of("Authorization", password)
        );

        assertEquals(HttpStatus.OK.getCode(), response.statusCode());
        assertFalse(response.headers().firstValue("Set-Cookie").isEmpty());
        checkDefaultHeaders(response);
        assertEquals("keep-alive", response.headers().firstValue("Connection").orElse(null));

        assertEquals(

            "timeout=" + ApplicationProperties.HTTP_SERVER_KEEP_ALIVE_DURATION.toSeconds(),
            response.headers().firstValue("Keep-Alive").orElse(null)
        );

        final String setCookie = response.headers().firstValue("Set-Cookie").get();
        final String sessionId = extractSessionId(setCookie);

        assertTrue(!sessionId.isEmpty());
        return sessionId;
    }

    ///..
    protected static String extractSessionId(final String setCookieValue) {

        final int start = setCookieValue.indexOf(ApplicationProperties.SESSION_COOKIE_NAME) + ApplicationProperties.SESSION_COOKIE_NAME.length();
        final int end = setCookieValue.indexOf(';', start);

        return end == -1 ? setCookieValue.substring(start) : setCookieValue.substring(start, end);
    }

    ///..
    protected static Map<String, String> sessionHeaders(final String sessionId) {

        final Map<String, String> headers = new HashMap<>();
        headers.put("Cookie", ApplicationProperties.SESSION_COOKIE_NAME + sessionId);

        return headers;
    }

    ///..
    protected static void logout(final String sessionId) throws Exception {

        final HttpResponse<byte[]> response = exchange(DASHBOARD_PORT, Api.LOGOUT.getPath(), HttpMethod.DELETE, sessionHeaders(sessionId));

        assertEquals(HttpStatus.OK.getCode(), response.statusCode());
        assertEquals("cookies", response.headers().firstValue("Clear-Site-Data").orElse(null));
        checkDefaultHeaders(response);
    }

    ///..
    protected static byte[] concat(final byte[]... arrays) {

        int length = 0;

        for(final byte[] array : arrays) {

            length += array.length;
        }

        final byte[] result = new byte[length];
        int offset = 0;

        for(final byte[] array : arrays) {

            System.arraycopy(array, 0, result, offset, array.length);
            offset += array.length;
        }

        return result;
    }

    ///..
    protected static void checkResponsive() throws Exception {

        final HttpResponse<?> response = exchange(SITE_PORT, ApplicationProperties.HOMEPAGE_PATH, HttpMethod.GET, Map.of());

        assertEquals(HttpStatus.OK.getCode(), response.statusCode());
        checkHeadersForContent(response, true);
    }

    ///..
    protected static void checkDefaultHeaders(final HttpResponse<?> response) {

        checkDefaultHeadersForContent(response);
        assertEquals("default-src 'none'", response.headers().firstValue("Content-Security-Policy").orElse(null));
    }

    ///..
    protected static void checkDefaultHeadersForContent(final HttpResponse<?> response) {

        assertFalse(response.headers().firstValue("Date").isEmpty());
        assertEquals("no-cache", response.headers().firstValue("Cache-Control").orElse(null));
        assertEquals("SAMEORIGIN", response.headers().firstValue("X-Frame-Options").orElse(null));
        assertEquals("nosniff", response.headers().firstValue("X-Content-Type-Options").orElse(null));
        assertEquals("max-age=63072000; includeSubDomains", response.headers().firstValue("Strict-Transport-Security").orElse(null));
    }

    ///..
    protected static void checkHeadersForContent(final HttpResponse<?> response, final boolean checkCache) {

        assertFalse(response.headers().firstValue("Date").isEmpty());
        assertEquals("SAMEORIGIN", response.headers().firstValue("X-Frame-Options").orElse(null));
        assertEquals("nosniff", response.headers().firstValue("X-Content-Type-Options").orElse(null));
        assertEquals("max-age=63072000; includeSubDomains", response.headers().firstValue("Strict-Transport-Security").orElse(null));
        assertEquals("gzip", response.headers().firstValue("Content-Encoding").orElse(null));

        if(checkCache) assertEquals("max-age=" + Duration.ofDays(7).toSeconds() + ", public", response.headers().firstValue("Cache-Control").orElse(null));
    }

    ///.
    private static void waitForReady(final int port, final String request) throws IllegalStateException {

        final long deadline = System.currentTimeMillis() + 10000;

        while(System.currentTimeMillis() < deadline) {

            try {

                if(extractStatusCode(rawRequest(port, request.getBytes(StandardCharsets.ISO_8859_1))) == HttpStatus.OK.getCode()) {

                    return;
                }
            }

            catch(final IOException _) {

                System.err.println("Got exception while waiting for ready");
            }

            GenericUtils.silentSleep(500);
        }

        throw new IllegalStateException("Server on port '" + port + "' did not become ready in time");
    }

    ///..
    private static int parseContentLength(final String header) {

        for(final String line : header.split("\r\n")) {

            if(line.startsWith("content-length:")) {

                try {

                    return Integer.parseInt(line.substring("content-length:".length()).trim());
                }

                catch(final NumberFormatException _) {

                    return -1;
                }
            }
        }

        return -1;
    }

    ///..
    private static void readExactly(final InputStream inputStream, final ByteArrayOutputStream buffer, final int length) throws IOException {

        final byte[] chunk = new byte[8192];
        int remaining = length;

        while(remaining > 0) {

            final int read = inputStream.read(chunk, 0, Math.min(chunk.length, remaining));
            if(read == -1) throw new IOException("Connection closed before the full body was received");

            buffer.write(chunk, 0, read);
            remaining -= read;
        }
    }

    ///..
    private static void readChunkedBody(final InputStream inputStream, final ByteArrayOutputStream buffer) throws IOException {

        while(true) {

            final int size = (int)Long.parseLong(CHUNKED_REGEX.split(readLine(inputStream))[0], 16);

            if(size == 0) {

                readLine(inputStream);
                break;
            }

            readExactly(inputStream, buffer, size);
            readLine(inputStream);
        }
    }

    ///..
    private static String readLine(final InputStream inputStream) throws IOException {

        final StringBuilder line = new StringBuilder();
        int byteRead;

        while((byteRead = inputStream.read()) != -1) {

            if(byteRead == '\n') break;
            if(byteRead != '\r') line.append((char)byteRead);
        }

        return line.toString();
    }

    ///
}
