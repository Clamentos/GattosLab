package io.github.clamentos.gattoslab.datastructures;

///
import java.io.Closeable;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

///
public abstract class OneTimeCloseable implements Closeable {

    ///
    private final AtomicBoolean isClosed;

    ///
    protected OneTimeCloseable() {

        this.isClosed = new AtomicBoolean();
    }

    ///
    @Override
    public void close() throws IOException {

        if(isClosed.compareAndSet(false, true)) {

            this.doClose();
        }
    }

    ///.
    protected abstract void doClose() throws IOException;

    ///..
    protected boolean isClosed() {

        return this.isClosed.get();
    }

    ///
}
