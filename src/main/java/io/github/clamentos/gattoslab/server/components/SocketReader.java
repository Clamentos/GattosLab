package io.github.clamentos.gattoslab.server.components;

///
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.exceptions.Failure;
import io.github.clamentos.gattoslab.exceptions.HandlingException;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

///..
import lombok.Getter;

///
public final class SocketReader {

    ///
    private static final long HEX_MULT_MIN = (Long.MIN_VALUE + 1) / 16;
    private static final long HEX_LIMIT = (HEX_MULT_MIN << 4) - (Long.MIN_VALUE + 1);

    ///.
    @Getter
    private final byte[] buffer;

    private final InputStream inputStream;

    ///..
    private final long maxTransferSize;

    ///..
    private long maxAllowedBytes;
    private int usableBytes;
    private int position;

    ///
    public SocketReader(final InputStream inputStream, final byte[] buffer) {

        this(inputStream, buffer, Long.MAX_VALUE);
    }

    ///..
    public SocketReader(final InputStream inputStream, final byte[] buffer, final long maxTransferSize) {

        this.buffer = buffer;
        this.inputStream = inputStream;

        this.maxTransferSize = maxTransferSize;

        this.maxAllowedBytes = maxTransferSize;
        this.usableBytes = 0;
        this.position = 0;
    }

    ///
    public void readLine(final MutableString mutableString) throws HandlingException, IOException {

        boolean crFound = false;
        mutableString.clear();

        while(true) {

            if(this.usableBytes == 0) this.fill();

            while(this.usableBytes > 0) {

                final byte currentByte = this.buffer[this.position++];
                this.usableBytes--;

                if(currentByte == '\r') {

                    crFound = true;
                }

                else if(currentByte == '\n' && crFound) {

                    mutableString.deleteLastCharUnsafe();
                    return;
                }

                mutableString.append(currentByte);
            }
        }
    }

    ///..
    public void transferTo(final OutputStream outputStream) throws HandlingException, IOException {

        this.transferTo(outputStream, Long.MAX_VALUE);
    }

    ///..
    public void transferTo(final OutputStream outputStream, final long amount) throws HandlingException, IOException {

        long remaining = amount;

        while(remaining > 0) {

            if(this.usableBytes == 0) this.fill();
            remaining -= this.dump(outputStream, remaining);
        }

        outputStream.flush();
    }

    ///..
    public void transferToChunked(final StreamWriter writer) throws HandlingException, IOException {

        final MutableString lineBuffer = new MutableString(256);

        while(true) {

            this.readLine(lineBuffer);

            writer.write(lineBuffer);
            writer.write(GenericUtils.getNewLineBytes());

            final long chunkSize = this.parseChunkSize(lineBuffer);
            if(chunkSize > Integer.MAX_VALUE) throw new HandlingException("Chunk size " + chunkSize + " too big", Failure.CHUNK_TOO_BIG);

            if(chunkSize == 0) {

                this.readLine(lineBuffer);
                writer.write(GenericUtils.getNewLineBytes());

                break;
            }

            final int chunkSizeInt = (int)chunkSize + 2;
            int remaining = chunkSizeInt - this.dump(writer, chunkSizeInt);

            while(remaining > 0) {

                if(this.usableBytes == 0) this.fill();
                remaining -= this.dump(writer, remaining);
            }
        }

        writer.flush();
    }

    ///..
    public void resetAllowed() {

        this.maxAllowedBytes = this.maxTransferSize;
    }

    ///.
    private void fill() throws HandlingException, IOException {

        final int bytesRead = this.inputStream.read(this.buffer, 0, this.buffer.length);
        if(bytesRead == -1) throw new EOFException();

        this.position = 0;
        this.maxAllowedBytes -= bytesRead;
        this.usableBytes += bytesRead;

        if(this.maxAllowedBytes < 0) throw new HandlingException("Transfer too big, max: " + this.maxTransferSize, Failure.TRANSFER_TOO_BIG);
    }

    ///..
    private int dump(final OutputStream outputStream, final long limit) throws IOException {

        final int length = (int)Math.min(this.usableBytes, limit);
        outputStream.write(this.buffer, this.position, length);

        this.position += length;
        this.usableBytes -= length;

        return length;
    }

    ///..
    private long parseChunkSize(final CharSequence charSequence) throws HandlingException {

        final int len = charSequence.length();
        if(len == 0) throw new HandlingException("Empty length chunk", Failure.MALFORMED_CHUNK_SIZE);

        final char firstChar = charSequence.charAt(0);

        if(!Character.isDigit(firstChar) && (firstChar < 65 || firstChar > 70) && (firstChar < 97 || firstChar > 102)) {

            throw new HandlingException("Malformed length chunk", Failure.MALFORMED_CHUNK_SIZE);
        }

        int i = 0;
        long digit = Character.digit(charSequence.charAt(i++), 16);
        long result = -(digit & 0xFF);
        boolean inRange = true;

        while(

            i < len &&
            (digit = Character.digit(charSequence.charAt(i++), 16)) >= 0 &&
            (inRange = (result > HEX_MULT_MIN || (result == HEX_MULT_MIN && digit <= HEX_LIMIT)))
        ) {

            result = (result << 4) - digit;
        }

        if(inRange && i == len) return -result;
        throw new HandlingException("Malformed length chunk", Failure.MALFORMED_CHUNK_SIZE);
    }

    ///
}
