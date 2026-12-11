package io.github.clamentos.gattoslab.datastructures;

///
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

///
public final class BufferPool {

    ///
    private final Queue<BufferPoolEntry> buffers;

    ///..
    private final int bufferSize;
    private final int age;

    ///
    public BufferPool(final int bufferSize, final int age) {

        this.buffers = new ConcurrentLinkedQueue<>();

        this.bufferSize = bufferSize;
        this.age = age;
    }

    ///
    public BufferPoolEntry aquire() {

        final BufferPoolEntry entry = this.buffers.poll();
        if(entry != null) return entry;

        return new BufferPoolEntry(this.bufferSize, this.age);
    }

    ///..
    public void release(final BufferPoolEntry entry) {

        this.buffers.offer(entry);
    }

    ///
}
