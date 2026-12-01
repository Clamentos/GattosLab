package io.github.clamentos.gattoslab.server.components;

///
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.exceptions.ReadTooBigException;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

///
public final class SocketReader {

    ///
    static final long HEX_MULT_MIN = Long.MIN_VALUE + 1 / 16;
    static final long HEX_LIMIT = (HEX_MULT_MIN << 4) - Long.MIN_VALUE + 1;

    ///.
    private final byte[] buffer;
    private final InputStream inputStream;

    ///..
    private final long maximumTransferSize;

    ///..
    private long maxAllowedBytes;
    private int usableBytes;
    private int position;

    ///
    public SocketReader(final InputStream inputStream, final int size, final long maximumTransferSize) {

        this.buffer = new byte[size];
        this.inputStream = inputStream;

        this.maximumTransferSize = maximumTransferSize;

        this.maxAllowedBytes = maximumTransferSize;
        this.usableBytes = 0;
        this.position = 0;
    }

    ///
    public boolean readLine(final MutableString mutableString) throws IOException {

        boolean crFound = false;
        mutableString.clear();

        while(true) {

            if(this.usableBytes == 0 && !this.fill()) return false;

            while(this.usableBytes > 0) {

                final byte currentByte = this.buffer[this.position++];
                this.usableBytes--;

                if(currentByte == '\r') {

                    crFound = true;
                }

                else if(currentByte == '\n' && crFound) {

                    mutableString.deleteLastCharUnsafe();
                    return true;
                }

                mutableString.append(currentByte);
            }
        }
    }

    ///..
    public void transferTo(final OutputStream outputStream, final int amount) throws IOException {

        if(amount > 0) {

            int remaining = amount;

            while(remaining > 0) {

                if(this.usableBytes == 0) this.fill();
                remaining -= this.dump(outputStream, remaining);
            }
        }

        outputStream.flush();
    }

    ///..
    public void transferToChunked(final StreamWriter writer) throws IOException {

        final MutableString lineBuffer = new MutableString(256);

        while(true) {

            final boolean isEof = this.readLine(lineBuffer);

            writer.write(lineBuffer);
            writer.write(GenericUtils.NEW_LINE_BYTES);

            if(isEof) throw new IOException("Unexpected EOF");
            final char firstChar = lineBuffer.charAt(0);

            if(!Character.isDigit(firstChar) && (firstChar < 65 || firstChar > 70) && (firstChar < 97 || firstChar > 102)) {

                throw new IOException("Illegal chunk size");
            }

            final long chunkSize = this.parseChunkSize(lineBuffer);
            if(chunkSize > Integer.MAX_VALUE) throw new IOException("Chunk too big");

            if(chunkSize == 0) {

                this.readLine(lineBuffer);
                writer.write(GenericUtils.NEW_LINE_BYTES);

                break;
            }

            final int chunkSizeInt = (int)chunkSize;
            int remaining = chunkSizeInt - this.dump(writer, chunkSizeInt);

            while(remaining > 0) {

                if(this.usableBytes == 0) this.fill();
                remaining -= this.dump(writer, remaining);
            }

            writer.write(GenericUtils.NEW_LINE_BYTES);
        }

        writer.flush();
    }

    ///..
    public void resetAllowed() {

        this.maxAllowedBytes = this.maximumTransferSize;
    }

    ///.
    private boolean fill() throws IOException {

        if(this.maxAllowedBytes <= 0) throw new ReadTooBigException("Transfer too big, maximum is " + this.maximumTransferSize + " bytes");

        final int bytesRead = this.inputStream.read(this.buffer, 0, this.buffer.length);
        if(bytesRead == -1) return false;

        this.position = 0;
        this.maxAllowedBytes -= bytesRead;
        this.usableBytes += bytesRead;

        return true;
    }

    ///..
    private int dump(final OutputStream outputStream, final int limit) throws IOException {

        final int length = Math.min(this.usableBytes, limit);
        outputStream.write(this.buffer, this.position, length);

        this.position = 0;
        this.usableBytes -= length;

        return length;
    }

    ///..
    public long parseChunkSize(final CharSequence charSequence) throws NumberFormatException {

        final int len = charSequence.length();

        int i = 0;
        long digit = Character.digit(charSequence.charAt(i++), 16);

        long result = -(digit & 0xFF);
        boolean inRange = true;

        while(i < len && (digit = Character.digit(charSequence.charAt(i++), 16)) >= 0 && (inRange = result > HEX_MULT_MIN || result == HEX_MULT_MIN && digit <= HEX_LIMIT)) {
    
            result = (result << 4) - digit;
        }

        if(inRange && i == len)  return -result;
        throw new NumberFormatException("Could not parse as hex '" + charSequence + "'");
    }

    ///
}
