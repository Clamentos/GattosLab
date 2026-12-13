package io.github.clamentos.gattoslab.server.components.connection;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.configuration.components.HttpProxy;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.server.components.SocketReader;

///..
import java.io.IOException;
import java.net.Socket;

///..
import lombok.Getter;

///
@Getter

///
public final class ProxyConnection extends Connection {

    ///
    private final SocketReader reader;
    private final StreamWriter writer;

    ///
    public ProxyConnection(final HttpProxy httpProxy, final byte[] inputBuffer, final byte[] outputBuffer) throws IOException {

        final Pair<String, Integer> destinationAddress = httpProxy.getDestinationAddress();
        final Socket socket = new Socket(destinationAddress.getA(), destinationAddress.getB());

        super(socket, null, null, httpProxy.getKeepAliveDuration());

        this.reader = new SocketReader(socket.getInputStream(), inputBuffer, ApplicationProperties.MAX_HTTP_PROXY_RESPONSE_SIZE);
        this.writer = new StreamWriter(socket.getOutputStream(), outputBuffer);
    }

    ///
    @Override
    public void close() throws IOException {

        this.writer.close();
        super.close();
    }

    ///
}
