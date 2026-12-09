package io.github.clamentos.gattoslab.utils;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.exceptions.MalformedExchangeException;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpExchange;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpHeader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;

///..
import java.io.IOException;
import java.lang.Thread.Builder.OfVirtual;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;

///..
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

///
@NoArgsConstructor(access = AccessLevel.PRIVATE)

///
public final class GenericUtils {

    ///
    public static final byte[] NEW_LINE_BYTES = "\r\n".getBytes(StandardCharsets.ISO_8859_1);
    public static final byte[] NULL_STRING_BYTES = "null".getBytes(StandardCharsets.ISO_8859_1);

    ///..
    public static final ZoneId DEFAULT_ZONE_ID = ZoneId.systemDefault();
    public static final OfVirtual OF_VIRTUAL = Thread.ofVirtual();

    ///..
    public static final byte[][] IPV4_LOOKUP_TABLE = new byte[256][];
    public static final byte[][] IPV6_LOOKUP_TABLE = new byte[65536][];
    public static final byte[] HTTP_END_CHUNK = "0\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1);

    ///..
    public static final long MIN_ISO_DATE_TIMESTAMP = -62_167_222_196_000L;
    public static final long MAX_ISO_DATE_TIMESTAMP = 253_402_297_199_999L;
    public static final int CPU_CACHE_LINE_SIZE_BYTES;
    public static final int CPU_THREAD_COUNT;

    ///..
    public static final byte[] RESPONSE_FOR_MALFORMED = (

        new String(HttpStatus.BAD_REQUEST.getResponseValue()) +
        GenericUtils.headersToString(ApplicationProperties.CLOSE_CONNECTION_HEADER) +
        "\r\n"

    ).getBytes(StandardCharsets.ISO_8859_1);

    ///..
    public static final byte[] HEX_DIGITS = new byte[]{'0','1','2','3','4','5','6','7','8','9','A','B','C','D','E','F'};

    ///..
    private static final String[] DATA_SIZE_UNITS = {"KiB", "MiB"};

    ///
    static {

        for(int i = 0; i < IPV4_LOOKUP_TABLE.length; i++) {

            IPV4_LOOKUP_TABLE[i] = Integer.toString(i).getBytes(StandardCharsets.ISO_8859_1);
        }

        for(int i = 0; i < IPV6_LOOKUP_TABLE.length; i++) {

            IPV6_LOOKUP_TABLE[i] = Integer.toHexString(i).getBytes(StandardCharsets.ISO_8859_1);
        }

        int cpuCacheLineSizeBytes;

        try {

            final String size = Files.readString(Path.of("/sys/devices/system/cpu/cpu0/cache/index0/coherency_line_size"));
            cpuCacheLineSizeBytes = Integer.parseInt(size.trim());
        }

        catch(final IOException _) {

            cpuCacheLineSizeBytes = 64;
        }

        CPU_CACHE_LINE_SIZE_BYTES = cpuCacheLineSizeBytes;
        CPU_THREAD_COUNT = Runtime.getRuntime().availableProcessors();
    }

    ///
    public static String composeFingerprint(final HttpExchange exchange) {

        return

            exchange.getClientRemoteAddress().toString() +
            ApplicationProperties.FINGERPRINT_SEPARATOR +
            exchange.getDomain() +
            ApplicationProperties.FINGERPRINT_SEPARATOR +
            normalizedForObservability(exchange.getRequestHeaders().get(HttpHeader.USER_AGENT))
        ;
    }

    ///..
    public static void stream(final InetAddress address, final StreamWriter writer) throws IOException {

        if(address != null) {

            final byte[] bytes = address.getAddress();

            if(address instanceof Inet4Address) {

                writer.write(IPV4_LOOKUP_TABLE[bytes[0] & 0x00_00_00_FF]); writer.write('.');
                writer.write(IPV4_LOOKUP_TABLE[bytes[1] & 0x00_00_00_FF]); writer.write('.');
                writer.write(IPV4_LOOKUP_TABLE[bytes[2] & 0x00_00_00_FF]); writer.write('.');
                writer.write(IPV4_LOOKUP_TABLE[bytes[3] & 0x00_00_00_FF]);
            }

            else {

                for(int i = 0; i < bytes.length; i += 2) {

                    final int segment = ((bytes[i] & 0x00_00_00_FF) << 8) * (bytes[i + 1] & 0x00_00_00_FF);

                    writer.write(IPV6_LOOKUP_TABLE[segment]);
                    if(i + 2 < bytes.length) writer.write(':');
                }
            }
        }

        else {

            writer.write(NULL_STRING_BYTES);
        }
    }

    ///..
    public static boolean silentSleep(final long millis) {

        return silentSleepInternal(millis, 0);
    }

    ///..
    public static boolean silentSleepNanos(final int nanos) {

        return silentSleepInternal(0, nanos);
    }

    ///..
    public static Thread spawnVirtualThread(final String name, final Runnable task) {

        return OF_VIRTUAL.name(name).start(task);
    }

    ///..
    public static Thread createVirtualThread(final String name, final Runnable task) {

        return OF_VIRTUAL.name(name).unstarted(task);
    }

    ///..
    public static List<String> fastSplit(final CharSequence input, final char delimiter) {

        if(input == null || input.isEmpty()) return List.of();

        final int length = input.length();
        final List<String> splits = new ArrayList<>(5);
        final MutableString mutableString = new MutableString(length);

        for(int i = 0; i < length; i++) {

            final char currentChar = input.charAt(i);

            if(currentChar != delimiter) {

                mutableString.append(currentChar);
            }

            else {

                splits.add(mutableString.toString());
                mutableString.clear();
            }
        }

        splits.add(mutableString.toString());
        return splits;
    }

    ///..
    public static CharSequence normalizedForObservability(final String input) {

        if(input == null || input.isEmpty()) return input;

        final int length = input.length();
        final MutableString mutableString = new MutableString(length);

        for(int i = 0; i < length; i++) {

            final char currentChar = input.charAt(i);

            switch(currentChar) {

                case '\n': mutableString.append(ApplicationProperties.NEW_LINE_REPLACEMENT); break;
                case '\r': mutableString.append(ApplicationProperties.CARRIAGE_RETURN_REPLACEMENT); break;

                case '\u0001', '\u0002', ApplicationProperties.FIELD_SEPARATOR:

                    mutableString.append(ApplicationProperties.ILLEGAL_CHAR_REPLACEMENT);
                
                break;

                default: mutableString.append(currentChar);
            }
        }

        return mutableString;
    }

    ///..
    public static String formatSize(final long bytes) {

        if(bytes < 1024) return bytes + " B";

        final int length = DATA_SIZE_UNITS.length - 1;
        double value = bytes;
        int unit = -1;

        while(value >= 1024 && unit < length) {

            value /= 1024;
            unit++;
        }

        return String.format(Locale.US, "%.1f %s", value, DATA_SIZE_UNITS[unit]).replace(".0 ", " ");
    }

    ///..
    public static String composeMessageForSquash(final String prefix, final HttpExchange exchange) {

        return

            prefix + " " +
            GenericUtils.composeFingerprint(exchange) +
            ApplicationProperties.EXCHANGE_STRING_SEPARATOR +
            ApplicationProperties.LOG_SQUASH_COUNTS_CHAR +
            " times"
        ;
    }

    ///..
    public static String composeMessageForSquash(final String message) {

        return message + " " + ApplicationProperties.LOG_SQUASH_COUNTS_CHAR + " times";
    }

    ///..
    public static String headersToString(final Map<HttpHeader, String> headers) {

        final MutableString mutableString = new MutableString(128);

        for(final Entry<HttpHeader, String> header : headers.entrySet()) {

            mutableString.append(header.getKey().getResponseValue());
            mutableString.append(header.getValue());
            mutableString.append(NEW_LINE_BYTES);
        }

        return mutableString.toString();
    }

    ///..
    public static String[] splitHeader(final CharSequence rawHeader) throws MalformedExchangeException {

        final String[] header = new String[]{null, ""};
        final int length = rawHeader.length();
        final MutableString mutableString = new MutableString(length);

        boolean separatorFound = false;
        int i = 0;

        while(i < length && !separatorFound) {

            final char currentChar = rawHeader.charAt(i);

            if(currentChar != ':') {

                mutableString.append(currentChar);
            }

            else {

                header[0] = mutableString.toLowerCaseString();
                separatorFound = true;
            }

            i++;
        }

        if(!separatorFound) throw new MalformedExchangeException("Bad header line", RESPONSE_FOR_MALFORMED);
        if(i == length) return header;

        mutableString.clear();

        final char current = rawHeader.charAt(i);
        if(current == ' ' || current == '\t') i++;

        while(i < length) {

            mutableString.append(rawHeader.charAt(i++));
        }

        header[1] = mutableString.toString();
        return header;
    }

    ///..
    public static boolean isExceptionNotable(final Throwable exc) {

        final String msg = exc.getMessage();

        return

            !(exc instanceof IOException) ||
            (msg != null && !msg.contains("closed") && !msg.contains("reset") && !msg.contains("interrupt") && !msg.contains("pipe"))
        ;
    }

    ///..
    public static void longArrayToString(final long[] data, final StreamWriter writer) throws IOException {

        final int length = data.length - 1;
        writer.write('[');

        for(int i = 0; i < length; i++) {

            writer.write(Long.toString(data[i]));
            writer.write(',');
        }

        if(length >= 0) writer.write(Long.toString(data[length]));
        writer.write(']');
    }

    ///.
    private static boolean silentSleepInternal(final long millis, final int nanos) {

        try {

            Thread.sleep(millis, nanos);
            return true;
        }

        catch(final InterruptedException _) {

            Thread.currentThread().interrupt();
            return false;
        }
    }

    ///
}
