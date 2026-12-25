package io.github.clamentos.gattoslab;

///
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

///..
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.configuration.components.HttpProxy;
import io.github.clamentos.gattoslab.configuration.components.RawProxy;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.exceptions.HandlingException;
import io.github.clamentos.gattoslab.observability.logging.entities.LogEvent;
import io.github.clamentos.gattoslab.observability.logging.entities.components.LogSeverity;
import io.github.clamentos.gattoslab.scheduling.components.SimpleCron;
import io.github.clamentos.gattoslab.server.components.SocketReader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;

///..
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;

///..
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

///
class SimpleUnitTests {

    ///
    private static final int BUFFER_SIZE = 8;

    ///..
    @BeforeAll
    static void startApplication() {

        // do not start the app
    }

    ///..
    @AfterAll
    static void stopApplication() {

        // do not stop the app
    }

    ///
    @Test
    void readLineStripsCrlf() throws HandlingException, IOException {

        final SocketReader reader = new SocketReader(bytes("abc\r\ndef\r\n"), new byte[BUFFER_SIZE], Long.MAX_VALUE);
        final MutableString line = new MutableString(16);

        reader.readLine(line);
        assertEquals("abc", line.toString());

        reader.readLine(line);
        assertEquals("def", line.toString());

        assertThrows(EOFException.class, () -> reader.readLine(line));
    }

    ///..
    @Test
    void readLineHandlesEmptyLine() throws HandlingException, IOException {

        final SocketReader reader = new SocketReader(bytes("\r\nx\r\n"), new byte[BUFFER_SIZE], Long.MAX_VALUE);
        final MutableString line = new MutableString(16);

        reader.readLine(line);
        assertTrue(line.isEmpty());

        reader.readLine(line);
        assertEquals("x", line.toString());

        assertThrows(EOFException.class, () -> reader.readLine(line));
    }

    ///..
    @Test
    void readLineKeepsLoneLf() throws HandlingException, IOException {

        final SocketReader reader = new SocketReader(bytes("a\nb\r\n"), new byte[BUFFER_SIZE], Long.MAX_VALUE);
        final MutableString line = new MutableString(16);

        reader.readLine(line);
        assertEquals("a\nb", line.toString());

        assertThrows(EOFException.class, () -> reader.readLine(line));
    }

    ///..
    @Test
    void readLineSpansBufferFills() throws HandlingException, IOException {

        final SocketReader reader = new SocketReader(bytes("hello\r\nworld\r\n"), new byte[4], Long.MAX_VALUE);
        final MutableString line = new MutableString(16);

        reader.readLine(line);
        assertEquals("hello", line.toString());

        reader.readLine(line);
        assertEquals("world", line.toString());

        assertThrows(EOFException.class, () -> reader.readLine(line));
    }

    ///..
    @Test
    void readLineOnEmptyStreamReturnsEof() {

        final SocketReader reader = new SocketReader(bytes(""), new byte[BUFFER_SIZE], Long.MAX_VALUE);
        assertThrows(EOFException.class, () -> reader.readLine(new MutableString(16)));
    }

    ///..
    @Test
    void readLineWithoutTrailingCrlnGivesException() {

        final SocketReader reader = new SocketReader(bytes("abc"), new byte[BUFFER_SIZE], Long.MAX_VALUE);
        assertThrows(EOFException.class, () -> reader.readLine(new MutableString(16)));
    }

    ///..
    @Test
    void transferToCopiesExactlyTheRequestedAmount() throws HandlingException, IOException {

        final SocketReader reader = new SocketReader(bytes("0123456789"), new byte[BUFFER_SIZE], Long.MAX_VALUE);
        final ByteArrayOutputStream out = new ByteArrayOutputStream();

        reader.transferTo(out, 4);
        assertEquals("0123", out.toString(StandardCharsets.ISO_8859_1));

        reader.transferTo(out, 3);
        assertEquals("0123456", out.toString(StandardCharsets.ISO_8859_1));

        reader.transferTo(out, 3);
        assertEquals("0123456789", out.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void transferToSpansBufferFills() throws HandlingException, IOException {

        final byte[] payload = new byte[100];

        for(int i = 0; i < payload.length; i++) {

            payload[i] = (byte)('a' + (i % 26));
        }

        final SocketReader reader = new SocketReader(new ByteArrayInputStream(payload), new byte[7], Long.MAX_VALUE);
        final ByteArrayOutputStream out = new ByteArrayOutputStream();

        reader.transferTo(out, 100);
        assertArrayEquals(payload, out.toByteArray());
    }

    ///..
    @Test
    void transferToEnforcesMaximumTransferSize() throws HandlingException, IOException {

        final SocketReader reader = new SocketReader(bytes("0123456789"), new byte[4], 5);
        final ByteArrayOutputStream out = new ByteArrayOutputStream();

        reader.transferTo(out, 4);

        assertEquals("0123", out.toString(StandardCharsets.ISO_8859_1));
        assertThrows(HandlingException.class, () -> reader.transferTo(new ByteArrayOutputStream(), 1));
    }

    ///..
    @Test
    void resetAllowedRestoresTheTransferBudget() throws HandlingException, IOException {

        final SocketReader reader = new SocketReader(bytes("0123456789"), new byte[4], 5);
        final ByteArrayOutputStream out = new ByteArrayOutputStream();

        reader.transferTo(out, 4);
        reader.resetAllowed();
        reader.transferTo(out, 3);

        assertEquals("0123456", out.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void transferToChunkedHandlesEmptyBody() throws HandlingException, IOException {

        final SocketReader reader = new SocketReader(bytes("0\r\n\r\n"), new byte[BUFFER_SIZE], Long.MAX_VALUE);
        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();

        reader.transferToChunked(new StreamWriter(delegate, 64));
        assertEquals("0\r\n\r\n", delegate.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void transferToChunkedPassesThroughWellFormedBodies() throws HandlingException, IOException {

        final String chunked = "5\r\nhello\r\n6\r\nworld!\r\n0\r\n\r\n";
        final SocketReader reader = new SocketReader(bytes(chunked), new byte[BUFFER_SIZE], Long.MAX_VALUE);
        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();

        reader.transferToChunked(new StreamWriter(delegate, 64));
        assertEquals(chunked, delegate.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void transferToChunkedRejectsIllegalChunkSize() {

        final SocketReader reader = new SocketReader(bytes("GARBAGE\r\n0\r\n\r\n"), new byte[BUFFER_SIZE], Long.MAX_VALUE);
        final StreamWriter writer = new StreamWriter(new ByteArrayOutputStream(), 64);

        final HandlingException exc = assertThrows(HandlingException.class, () -> reader.transferToChunked(writer));
        assertEquals("Malformed length chunk", exc.getMessage());
    }

    ///..
    @Test
    void transferToChunkedRejectsOversizedChunk() {

        final SocketReader reader = new SocketReader(bytes("8000000000000001\r\n"), new byte[BUFFER_SIZE], Long.MAX_VALUE);
        final StreamWriter writer = new StreamWriter(new ByteArrayOutputStream(), 64);

        final HandlingException error = assertThrows(HandlingException.class, () -> reader.transferToChunked(writer));
        assertEquals("Malformed length chunk", error.getMessage());
    }

    ///..
    @Test
    void transferToChunkedRejectsMissingTerminator() {

        final SocketReader reader = new SocketReader(bytes("5\r\nhello\r\n"), new byte[BUFFER_SIZE], Long.MAX_VALUE);
        final StreamWriter writer = new StreamWriter(new ByteArrayOutputStream(), 64);

        assertThrows(EOFException.class, () -> reader.transferToChunked(writer));
    }

    ///..
    @Test
    void socketReaderRandomTransfers() throws HandlingException, IOException {

        final long seed = 12394821204L;
        final int bound = 16777216;

        final Random random = new Random(seed);
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();

        for(int i = 0; i < 128; i++) {

            final byte[] data = new byte[random.nextInt(bound)];
            final ByteArrayInputStream bais = new ByteArrayInputStream(data);

            final int bufferSize = random.nextInt(bound);
            final SocketReader reader = new SocketReader(bais, new byte[bufferSize], Long.MAX_VALUE);

            baos.reset();
            random.nextBytes(data);
            reader.transferTo(baos, data.length);

            assertArrayEquals(data, baos.toByteArray(), "Params: data.length = " + data.length + ", bufferSize = " + bufferSize);
        }
    }

    ///..
    @Test
    void writerDoesBuffering() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.write('A');
        writer.write('B');
        writer.write('C');

        assertEquals(0, delegate.size());

        writer.close();
        assertEquals("ABC", delegate.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void writeIntTruncates() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.write(0x12345678);
        writer.close();

        assertArrayEquals(new byte[]{(byte)0x78}, delegate.toByteArray());
    }

    ///..
    @Test
    void writeCharTruncates() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.write('é');
        writer.close();

        assertArrayEquals("é".getBytes(StandardCharsets.ISO_8859_1), delegate.toByteArray());
    }

    ///..
    @Test
    void writeByteArrayRespectsOffsetAndLength() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.write(new byte[]{0, 1, 2, 3, 4}, 1, 3);
        writer.close();

        assertArrayEquals(new byte[]{1, 2, 3}, delegate.toByteArray());
    }

    ///..
    @Test
    void writeNothing() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.write(new byte[]{0, 1, 2, 3, 4}, 1, 0);
        writer.close();

        assertArrayEquals(new byte[0], delegate.toByteArray());
    }

    ///..
    @Test
    void writeEmptyArray() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.write(new byte[0], 0, 0);
        writer.close();

        assertArrayEquals(new byte[0], delegate.toByteArray());
    }

    ///..
    @Test
    void writeCharSequenceTrucatesChars() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.write("héllo");
        writer.close();

        assertArrayEquals("héllo".getBytes(StandardCharsets.ISO_8859_1), delegate.toByteArray());
    }

    ///..
    @Test
    void writeLargerThanBuffer() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 4);
        final byte[] payload = new byte[100];

        for(int i = 0; i < payload.length; i++) {

            payload[i] = (byte)i;
        }

        writer.write(payload, 0, payload.length);
        writer.close();

        assertArrayEquals(payload, delegate.toByteArray());
    }

    ///..
    @Test
    void flushNothing() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.close();
        assertEquals(0, delegate.size());
    }

    ///..
    @Test
    void closeFlushesAndClosesDelegate() throws IOException {

        final boolean[] closed = new boolean[]{false};

        final OutputStream tracking = new ByteArrayOutputStream() {

            @Override
            public void close() throws IOException {

                closed[0] = true;
                super.close();
            }
        };

        final StreamWriter writer = new StreamWriter(tracking, 16);

        writer.write("data");
        writer.close();

        assertEquals("data", ((ByteArrayOutputStream)tracking).toString(StandardCharsets.ISO_8859_1));
        assertTrue(closed[0]);
    }

    ///..
    @Test
    void writeForObservability() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 64);

        writer.writeForObservability("a\nb\rc\u0001d\u0002e|f");
        writer.close();

        final String expected =

            "a" + ApplicationProperties.NEW_LINE_REPLACEMENT +
            "b" + ApplicationProperties.CARRIAGE_RETURN_REPLACEMENT +
            "c" + ApplicationProperties.ILLEGAL_CHAR_REPLACEMENT +
            "d" + ApplicationProperties.ILLEGAL_CHAR_REPLACEMENT +
            "e" + ApplicationProperties.ILLEGAL_CHAR_REPLACEMENT +
            "f"
        ;

        assertEquals(expected, delegate.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void writeForObservabilityLargerThanBuffer() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 4);

        writer.writeForObservability("a\nb|".repeat(50));
        writer.close();

        assertEquals("a\u0001b\u0000".repeat(50), delegate.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void chunkedWithNoData() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.startChunked();
        writer.endChunked();
        writer.close();

        assertEquals("0\r\n\r\n", delegate.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void chunkedPartialDataIsReSizedOnEnd() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.startChunked();
        writer.write("ABCDE");
        writer.endChunked();
        writer.close();

        assertEquals("5\r\nABCDE\r\n0\r\n\r\n", delegate.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void chunkedFullChunkIsEmittedWithPrecomputedSize() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.startChunked();
        writer.write("ABCDEFGHIJKLMN");
        writer.endChunked();
        writer.close();

        assertEquals("B\r\nABCDEFGHIJK\r\n3\r\nLMN\r\n0\r\n\r\n", delegate.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void chunkedMixedFullAndPartialChunks() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.startChunked();
        writer.write("ABCDEFGHIJKLMN");
        writer.write("XY");
        writer.endChunked();
        writer.close();

        assertEquals("B\r\nABCDEFGHIJK\r\n5\r\nLMNXY\r\n0\r\n\r\n", delegate.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void chunkedFlushesPendingDataFirst() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.write("pre");
        writer.startChunked();

        assertEquals("pre", delegate.toString(StandardCharsets.ISO_8859_1));

        writer.endChunked();
        writer.close();

        assertEquals("pre0\r\n\r\n", delegate.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void writerResetsAfterEndChunked() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);

        writer.startChunked();
        writer.write("AB");
        writer.endChunked();
        writer.write("post");
        writer.close();

        assertEquals("2\r\nAB\r\n0\r\n\r\npost", delegate.toString(StandardCharsets.ISO_8859_1));
    }

    ///..
    @Test
    void chunkedOutputDecodesToTheWrittenPayload() throws IOException {

        final ByteArrayOutputStream delegate = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(delegate, 16);
        final String payload = "The quick brown fox jumps over the lazy dog";

        writer.startChunked();
        writer.write(payload);
        writer.endChunked();
        writer.close();

        assertEquals(payload, decodeChunked(delegate.toByteArray()));
    }

    ///..
    @Test
    void streamWriterRandomTransfers() throws IOException {

        final long seed = 12394821204L;
        final int bound = 16777216;

        final Random random = new Random(seed);
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();

        for(int i = 0; i < 128; i++) {

            final byte[] data = new byte[random.nextInt(bound)];
            final int bufferSize = random.nextInt(bound);
            final StreamWriter writer = new StreamWriter(baos, bufferSize);

            baos.reset();
            random.nextBytes(data);
            writer.write(data);
            writer.close();

            assertArrayEquals(data, baos.toByteArray(), "Params: data.length = " + data.length + ", bufferSize = " + bufferSize);
        }
    }

    ///..
    @Test
    void decodeHttpStatus() {

        for(final HttpStatus status : HttpStatus.values()) {

            assertEquals(status, HttpStatus.decode(status.getCode()));
        }

        assertEquals(HttpStatus.UNMAPPED, HttpStatus.decode(0));
        assertEquals(HttpStatus.UNMAPPED, HttpStatus.decode(1));
        assertEquals(HttpStatus.UNMAPPED, HttpStatus.decode(-1));
        assertEquals(HttpStatus.UNMAPPED, HttpStatus.decode(Integer.MIN_VALUE));
        assertEquals(HttpStatus.UNMAPPED, HttpStatus.decode(Integer.MAX_VALUE));
    }

    ///..
    @Test
    void httpProxyEquals() {

        final HttpProxy proxy = new HttpProxy(new Pair<>("foo", 8080), 123, "test-host");

        assertEquals(proxy, new HttpProxy(new Pair<>("foo", 8080), 123, "test-host"));
        assertEquals(proxy, new HttpProxy(new Pair<>("bar", 8081), 567, "test-host"));
        assertNotEquals(proxy, new HttpProxy(new Pair<>("foo", 8080), 123, "test-host-different"));
    }

    ///..
    @Test
    void rawProxyEquals() {

        final RawProxy proxy = new RawProxy(new Pair<>("foo", 8080), new Pair<>("bar", 8081), false, 123);

        assertEquals(proxy, new RawProxy(new Pair<>("foo", 8080), new Pair<>("bar", 8081), false, 123));
        assertEquals(proxy, new RawProxy(new Pair<>("foo", 8080), new Pair<>("foobar", 8082), true, 456));
        assertNotEquals(proxy, new RawProxy(new Pair<>("foobar", 8082), new Pair<>("bar", 8081), false, 123));
    }

    ///..
    @Test
    void simpleCronBadString() {

        assertThrows(IllegalArgumentException.class, () -> new SimpleCron(null, "asd123asd", null, null));
        assertThrows(IllegalArgumentException.class, () -> new SimpleCron(null, "", null, null));
        assertThrows(IllegalArgumentException.class, () -> new SimpleCron(null, "s", null, null));
        assertThrows(IllegalArgumentException.class, () -> new SimpleCron(null, "m", null, null));
        assertThrows(IllegalArgumentException.class, () -> new SimpleCron(null, "h", null, null));
        assertThrows(IllegalArgumentException.class, () -> new SimpleCron(null, "d2", null, null));
        assertThrows(IllegalArgumentException.class, () -> new SimpleCron(null, "s0", null, null));
        assertThrows(IllegalArgumentException.class, () -> new SimpleCron(null, "m0", null, null));
        assertThrows(IllegalArgumentException.class, () -> new SimpleCron(null, "h0", null, null));
        assertDoesNotThrow(() -> new SimpleCron(null, "m2", null, null));
        assertDoesNotThrow(() -> new SimpleCron(null, "h2", null, null));
    }

    ///..
    @Test
    void logEntityWithException() {

        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        final StreamWriter writer = new StreamWriter(baos, BUFFER_SIZE);

        final LogEvent log = new LogEvent();
        log.setTimestamp(System.currentTimeMillis());
        log.setSeverity(LogSeverity.ERROR);
        log.setThread(Thread.currentThread().getName());
        log.setLogger("tester");
        log.setMessage("foobar");
        log.setException(new RuntimeException("the exception message"));

        assertDoesNotThrow(() -> {

            log.stream(writer);
            writer.flush();
        });

        assertTrue(baos.toByteArray().length > 0);
    }

    ///..
    private static String decodeChunked(final byte[] data) {

        final String raw = new String(data, StandardCharsets.ISO_8859_1);
        final StringBuilder payload = new StringBuilder();

        int index = 0;

        while(true) {

            final int lineEnd = raw.indexOf("\r\n", index);
            final int size = Integer.parseInt(raw.substring(index, lineEnd), 16);

            if(size == 0) break;

            index = lineEnd + 2;
            payload.append(raw, index, index + size);
            index += size + 2;
        }

        return payload.toString();
    }

    ///.
    private static ByteArrayInputStream bytes(final String data) {

        return new ByteArrayInputStream(data.getBytes(StandardCharsets.ISO_8859_1));
    }

    ///
}
