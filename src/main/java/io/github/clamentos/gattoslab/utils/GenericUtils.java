package io.github.clamentos.gattoslab.utils;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.exceptions.Failure;
import io.github.clamentos.gattoslab.exceptions.HandlingException;
import io.github.clamentos.gattoslab.observability.logging.LoggerRoot;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpExchange;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpHeader;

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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

///..
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

///
@NoArgsConstructor(access = AccessLevel.PRIVATE)

///
public final class GenericUtils {

    ///
    public static final ZoneId DEFAULT_ZONE_ID = ZoneId.systemDefault();
    public static final long MIN_ISO_DATE_TIMESTAMP = -62_167_222_196_000L;
    public static final long MAX_ISO_DATE_TIMESTAMP = 253_402_297_199_999L;
    public static final int CPU_CACHE_LINE_SIZE_BYTES;
    public static final int CPU_THREAD_COUNT;

    ///..
    private static final OfVirtual OF_VIRTUAL = Thread.ofVirtual();
    private static final String[] DATA_SIZE_UNITS = {"KiB", "MiB"};
    private static final byte[] NEW_LINE_BYTES = "\r\n".getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[][] IPV4_LOOKUP_TABLE = new byte[256][];
    private static final byte[][] IPV6_LOOKUP_TABLE = new byte[65536][];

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

        catch(final IOException exc) {

            LoggerRoot.logStderr("Could not get CPU cache line size, will use the default of 64B", exc);
            cpuCacheLineSizeBytes = 64;
        }

        CPU_CACHE_LINE_SIZE_BYTES = cpuCacheLineSizeBytes;
        CPU_THREAD_COUNT = Runtime.getRuntime().availableProcessors();
    }

    ///
    public static byte[] getNewLineBytes() {

        return NEW_LINE_BYTES;
    }

    ///..
    public static String composeFingerprint(final HttpExchange exchange) {

        return

            exchange.getClientRemoteAddress().toString() +
            ApplicationProperties.FINGERPRINT_SEPARATOR +
            normalizedForObservability(exchange.getDomain()) +
            ApplicationProperties.FINGERPRINT_SEPARATOR +
            normalizedForObservability(exchange.getRequestHeaders().get(HttpHeader.USER_AGENT))
        ;
    }

    ///..
    public static String composeMessageForSquash(final String prefix, final HttpExchange exchange) {

        return

            prefix + " " +
            GenericUtils.composeFingerprint(exchange) +
            ApplicationProperties.FINGERPRINT_SEPARATOR +
            ApplicationProperties.LOG_SQUASH_COUNTS_CHAR +
            " times"
        ;
    }

    ///..
    public static String composeMessageForSquash(final String message) {

        return message + " " + ApplicationProperties.LOG_SQUASH_COUNTS_CHAR + " times";
    }

    ///..
    public static void stream(final InetAddress address, final StreamWriter writer) throws IOException {

        final byte[] bytes = address.getAddress();

        if(address instanceof Inet4Address) {

            writer.write(IPV4_LOOKUP_TABLE[bytes[0] & 0xFF]); writer.write('.');
            writer.write(IPV4_LOOKUP_TABLE[bytes[1] & 0xFF]); writer.write('.');
            writer.write(IPV4_LOOKUP_TABLE[bytes[2] & 0xFF]); writer.write('.');
            writer.write(IPV4_LOOKUP_TABLE[bytes[3] & 0xFF]);
        }

        else {

            for(int i = 0; i < bytes.length; i += 2) {

                final int segment = ((bytes[i] & 0xFF) << 8) * (bytes[i + 1] & 0xFF);

                writer.write(IPV6_LOOKUP_TABLE[segment]);
                if(i + 2 < bytes.length) writer.write(':');
            }
        }
    }

    ///..
    public static void silentSleep(final long millis) {

        LockSupport.parkNanos(millis * 1_000_000);
    }

    ///..
    public static void silentSleepNanos(final int nanos) {

        LockSupport.parkNanos(nanos);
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
    public static String[] splitHeader(final CharSequence rawHeader) throws HandlingException {

        final String[] header = {null, ""};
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

        if(!separatorFound) throw new HandlingException("Malformed header: separator not found", Failure.BAD_HEADER_LINE);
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

    ///..
    public static int saturatedAdd(final AtomicInteger counter, final int maxValue) {

        return counter.getAndUpdate(currentValue -> Math.min(currentValue + 1, maxValue));
    }

    ///.
    private static CharSequence normalizedForObservability(final String input) {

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

    ///
}
