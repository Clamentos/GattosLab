package io.github.clamentos.gattoslab.server.components.connection;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.server.components.SocketReader;

///..
import java.io.IOException;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicBoolean;

///..
import lombok.Getter;

///
@Getter

///
public final class PooledConnection extends Connection {

    ///
    private final int index;
    private final SocketReader reader;
    private final StreamWriter writer;
    private final AtomicBoolean isBusy;

    ///
    public PooledConnection(final Pair<String, Integer> destination, final int index, final int age) throws IOException {

        final Socket socket = new Socket(destination.getA(), destination.getB());

        super(socket, null, age);
        this.index = index;

        this.reader = new SocketReader(

            socket.getInputStream(),
            ApplicationProperties.HTTP_PROXY_INPUT_BUFFER_SIZE,
            ApplicationProperties.MAX_HTTP_PROXY_RESPONSE_SIZE
        );

        this.writer = new StreamWriter(socket.getOutputStream(), ApplicationProperties.HTTP_PROXY_OUTPUT_BUFFER_SIZE);
        this.isBusy = new AtomicBoolean(true);
    }

    ///
    public boolean aquire() {

        return this.isBusy.compareAndSet(false, true);
    }

    ///..
    public void release() {

        this.reader.resetAllowed();
        this.isBusy.set(false);
    }

    ///..
    @Override
    public void close() throws IOException {

        this.writer.close();
        super.close();
    }

    ///
}
