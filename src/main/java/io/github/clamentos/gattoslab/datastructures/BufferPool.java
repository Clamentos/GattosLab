package io.github.clamentos.gattoslab.datastructures;

///
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

///
public final class BufferPool {

    ///
    private final Queue<byte[]> buffers;

    ///..
    private final int bufferSize;

    ///
    public BufferPool(final int bufferSize) {

        this.buffers = new ConcurrentLinkedQueue<>();
        this.bufferSize = bufferSize;
    }

    ///
    public byte[] aquire() {

        final byte[] entry = this.buffers.poll();
        if(entry != null) return entry;

        return new byte[this.bufferSize];
    }

    ///..
    public void release(final byte[] buffer) {

        this.buffers.offer(buffer);
    }

    ///..
    public void clear() {

        this.buffers.clear();
    }

    ///
}
