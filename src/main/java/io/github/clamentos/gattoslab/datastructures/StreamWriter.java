package io.github.clamentos.gattoslab.datastructures;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.io.OutputStream;

///..
import lombok.Getter;

///
public final class StreamWriter extends OutputStream {

    ///
    @Getter
    private final byte[] buffer;

    private final OutputStream outputStream;

    ///..
    private int bufferEnd;
    private int position;
    private int positionStart;
    private boolean isHttpChunkedMode;

    ///
    public StreamWriter(final OutputStream outputStream, final int bufferSize) {

        this.buffer = new byte[bufferSize];
        this.outputStream = outputStream;

        this.bufferEnd = bufferSize;
        this.position = 0;
        this.positionStart = 0;
        this.isHttpChunkedMode = false;
    }

    ///..
    public StreamWriter(final OutputStream outputStream, final byte[] buffer) {

        this.buffer = buffer;
        this.outputStream = outputStream;

        this.bufferEnd = buffer.length;
        this.position = 0;
        this.positionStart = 0;
        this.isHttpChunkedMode = false;
    }

    ///
    public void startChunked() throws IOException {

        if(this.isHttpChunkedMode) throw new IOException("HTTP chunked mode already active");
        if(this.bufferEnd < 6) throw new IOException("Buffer size must be at least 6 to support HTTP chunked mode");

        this.flush();

        this.isHttpChunkedMode = true;
        this.bufferEnd = this.buffer.length - 2;

        final int correction = (32 - Integer.numberOfLeadingZeros(this.bufferEnd - 2) + 3) >>> 2;
        final byte[] sizeChunk = this.sizeChunk(this.bufferEnd - 2 - correction);

        this.positionStart = sizeChunk.length;
        this.position = this.positionStart;

        this.buffer[this.buffer.length - 2] = '\r';
        this.buffer[this.buffer.length - 1] = '\n';

        System.arraycopy(sizeChunk, 0, this.buffer, 0, this.positionStart);
    }

    ///..
    public void endChunked() throws IOException {

        if(this.position > this.positionStart) {

            final byte[] sizeChunk = this.sizeChunk(this.position - this.positionStart);
            final int amountOfPadding = this.positionStart - sizeChunk.length;

            for(int i = 0; i < amountOfPadding; i++) {

                this.buffer[i] = '0';
            }

            for(int i = 0; i < sizeChunk.length; i++) {

                this.buffer[i + amountOfPadding] = sizeChunk[i];
            }

            this.buffer[this.position++] = '\r';
            this.buffer[this.position++] = '\n';

            this.outputStream.write(this.buffer, 0, this.position);
        }

        this.outputStream.write(GenericUtils.HTTP_END_CHUNK);
        this.outputStream.flush();

        this.isHttpChunkedMode = false;
        this.bufferEnd = this.buffer.length;
        this.positionStart = 0;
        this.position = 0;
    }

    ///..
    public void write(final CharSequence data) throws IOException {

        final int length = data.length();
        int dataIndex = 0;

        while(true) {

            int amountPossible = this.bufferEnd - this.position;

            while(amountPossible > 0 && dataIndex < length) {

                this.buffer[this.position++] = (byte)data.charAt(dataIndex++);
                amountPossible--;
            }

            if(dataIndex >= length) break;
            else this.flush();
        }
    }

    ///..
    public void writeForObservability(final CharSequence data) throws IOException {

        final int length = data.length();
        int dataIndex = 0;

        while(true) {

            int amountPossible = this.bufferEnd - this.position;

            while(amountPossible > 0 && dataIndex < length) {

                final char currentChar = data.charAt(dataIndex++);

                switch(currentChar) {

                    case '\n': this.buffer[this.position++] = ApplicationProperties.NEW_LINE_REPLACEMENT; break;
                    case '\r': this.buffer[this.position++] = ApplicationProperties.CARRIAGE_RETURN_REPLACEMENT; break;

                    case '\u0001', '\u0002', ApplicationProperties.FIELD_SEPARATOR:

                        this.buffer[this.position++] = ApplicationProperties.ILLEGAL_CHAR_REPLACEMENT;
                    
                    break;

                    default: this.buffer[this.position++] = (byte)currentChar;
                }

                amountPossible--;
            }

            if(dataIndex >= length) break;
            else this.flush();
        }
    }

    ///..
    public void write(final char data) throws IOException {

        if(this.position >= this.bufferEnd) this.flush();
        this.buffer[this.position++] = (byte)data;
    }

    ///..
    @Override
    public void write(final int data) throws IOException {

        if(this.position >= this.bufferEnd) this.flush();
        this.buffer[this.position++] = (byte)(data & 0x00_00_00_FF);
    }

    ///..
    @Override
    public void write(final byte[] data, final int start, final int length) throws IOException {

        int dataIndex = 0;

        while(true) {

            final int amount = Math.min(this.bufferEnd - this.position, length - dataIndex);
            System.arraycopy(data, dataIndex + start, this.buffer, this.position, amount);

            dataIndex += amount;
            this.position += amount;

            if(dataIndex >= length) break;
            else this.flush();
        }
    }

    ///..
    @Override
    public void flush() throws IOException {

        this.outputStream.write(this.buffer, 0, this.isHttpChunkedMode ? this.buffer.length : this.position);
        this.position = this.positionStart;
    }

    ///..
    @Override
    public void close() throws IOException {

        if(this.isHttpChunkedMode) this.endChunked();
        else this.flush();

        this.outputStream.close();
    }

    ///.
    private byte[] sizeChunk(final int value) {

        final int mag = (Integer.SIZE - Integer.numberOfLeadingZeros(value) + 3) >> 2;
        final int chars = Math.max(mag, 1);
        final byte[] buf = new byte[chars + 2];

        int charPos = chars;
        int val = value;

        do {

            buf[--charPos] = GenericUtils.HEX_DIGITS[val & 0x00_00_00_0F];
            val >>>= 4;

        } while(charPos > 0);

        buf[buf.length - 2] = '\r';
        buf[buf.length - 1] = '\n';

        return buf;
    }

    ///
}
