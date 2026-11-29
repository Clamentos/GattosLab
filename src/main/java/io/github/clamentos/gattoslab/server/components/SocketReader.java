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
    public CharSequence readLine() throws IOException {

        final MutableString mutableString = new MutableString(128);
        boolean crFound = false;

        while(true) {

            if(this.usableBytes == 0 && !this.fill()) return null;

            while(this.usableBytes > 0) {

                final byte currentByte = this.buffer[this.position++];
                this.usableBytes--;

                if(currentByte == '\r') {

                    crFound = true;
                }

                else if(currentByte == '\n' && crFound) {

                    mutableString.deleteLastCharUnsafe();
                    return mutableString;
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

        while(true) {

            final CharSequence chunkSizeLine = this.readLine();

            writer.write(chunkSizeLine);
            writer.write(GenericUtils.NEW_LINE_BYTES);

            if(chunkSizeLine == null) throw new IOException("Unexpected EOF");

            final long chunkSize = Long.parseLong(chunkSizeLine.toString());
            if(chunkSize > Integer.MAX_VALUE) throw new IOException("Chunk too big");

            if(chunkSize == 0) {

                this.readLine();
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

    ///
}
