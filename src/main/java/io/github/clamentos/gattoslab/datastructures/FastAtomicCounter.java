package io.github.clamentos.gattoslab.datastructures;

///
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.util.concurrent.atomic.AtomicLongArray;

///
public final class FastAtomicCounter {

    ///
    private final int dwordsPerCacheLine;
    private final AtomicLongArray paddedCounters;

    ///
    public FastAtomicCounter() {

        final int cacheLineSizeBytes = GenericUtils.CPU_CACHE_LINE_SIZE_BYTES;
        final int length = GenericUtils.CPU_THREAD_COUNT * cacheLineSizeBytes;

        this.dwordsPerCacheLine = cacheLineSizeBytes / Long.BYTES;
        this.paddedCounters = new AtomicLongArray(length);
    }

    ///
    public void increment() {

        final int index = (int)((Thread.currentThread().threadId() * this.dwordsPerCacheLine) % this.paddedCounters.length());
        this.paddedCounters.incrementAndGet(index);
    }

    ///..
    public void reset() {

        final int length = this.paddedCounters.length();

        for(int i = 0; i < length; i += this.dwordsPerCacheLine) {

            this.paddedCounters.set(i, 0);
        }
    }

    ///..
    public long get() {

        final int length = this.paddedCounters.length();
        long total = 0;

        for(int i = 0; i < length; i += this.dwordsPerCacheLine) {

            total += this.paddedCounters.get(i);
        }

        return total;
    }

    ///
}
