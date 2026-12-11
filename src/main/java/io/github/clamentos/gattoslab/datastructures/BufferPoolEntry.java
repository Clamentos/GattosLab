package io.github.clamentos.gattoslab.datastructures;

///
import java.util.concurrent.atomic.AtomicInteger;

///..
import lombok.Getter;

///
public final class BufferPoolEntry {

    ///
    @Getter
    private final byte[] buffer;

    ///..
    private final AtomicInteger age;

    ///
    public BufferPoolEntry(final int bufferSize, final int age) {

        this.buffer = new byte[bufferSize];
        this.age = new AtomicInteger(age);
    }

    ///
    public boolean isOld() {

        return this.age.get() == 0;
    }

    ///..
    public void advanceAge() {

        this.age.getAndIncrement();
    }

    ///
}
