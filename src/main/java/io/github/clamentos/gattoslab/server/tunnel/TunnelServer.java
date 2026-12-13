package io.github.clamentos.gattoslab.server.tunnel;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.configuration.components.RawProxy;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
import io.github.clamentos.gattoslab.server.Server;
import io.github.clamentos.gattoslab.server.components.Acceptor;
import io.github.clamentos.gattoslab.server.components.SocketReader;
import io.github.clamentos.gattoslab.server.components.connection.BufferType;
import io.github.clamentos.gattoslab.server.components.connection.Connection;
import io.github.clamentos.gattoslab.server.components.connection.ConnectionsTracker;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;

///..
import javax.net.ssl.SSLContext;

///
public final class TunnelServer extends Server {

    ///
    private final Acceptor[] acceptors;

    ///
    public TunnelServer(

        final SquashingLogger squashingLogger,
        final ConnectionsTracker connectionsTracker,
        final ApplicationProperties applicationProperties,
        final SSLContext sslContext

    ) throws IOException {

        super(new Logger(), squashingLogger, connectionsTracker);
        this.acceptors = this.createAcceptors(sslContext, applicationProperties.getTcpServers());
    }

    ///
    @Override
    protected void doClose() throws IOException {

        try {

            super.stopAcceptors(this.acceptors, ApplicationProperties.ACCEPTORS_SHUTDOWN_TIMEOUT);
        }

        catch(final InterruptedException _) {

            super.logger.error("Interrupted while closing, force quitting");
            Thread.currentThread().interrupt();
        }
    }

    ///.
    private void accept(

        final ServerSocket serverSocket,
        final Pair<String, Integer> listeningAddress,
        final Pair<String, Integer> destination,
        final int keepAliveDuration
    ) {

        while(!super.isClosed.get()) {

            try {

                final Socket client = serverSocket.accept();

                GenericUtils.spawnVirtualThread(

                    "gattos-lab-tcp-client-to-proxy-worker",
                    () -> this.tcpClientToProxy(client, listeningAddress, destination, keepAliveDuration)
                );
            }

            catch(final IOException | RuntimeException exc) {

                super.connectionsTracker.logException(exc);
            }
        }
    }

    ///..
    private void tcpClientToProxy(

        final Socket client,
        final Pair<String, Integer> listeningAddress,
        final Pair<String, Integer> destination,
        final int keepAliveDuration
    ) {

        final Connection connection = super.connectionsTracker.createConnection(client, listeningAddress);
        if(connection == null) return;

        final int lingerAmount = (int)ApplicationProperties.SOCKET_LINGER_DURATION.toSeconds();
        final boolean doLinger = lingerAmount > 0;

        Thread tcpTransmitter = null;
        byte[] buffer = null;

        try(final Socket proxyConnection = new Socket(destination.getA(), destination.getB())) {

            client.setSoLinger(doLinger, lingerAmount);
            client.setTcpNoDelay(ApplicationProperties.SOCKET_TCP_NO_DELAY);
            client.setSoTimeout(keepAliveDuration);

            proxyConnection.setSoLinger(doLinger, lingerAmount);
            proxyConnection.setTcpNoDelay(ApplicationProperties.SOCKET_TCP_NO_DELAY);
            proxyConnection.setSoTimeout(keepAliveDuration);

            tcpTransmitter = GenericUtils.spawnVirtualThread(

                "gattos-lab-tcp-proxy-to-client-worker",
                () -> this.tcpProxyToClient(connection, proxyConnection)
            );

            buffer = super.connectionsTracker.aquireBuffer(BufferType.TCP_PROXY);
            final SocketReader reader = new SocketReader(client.getInputStream(), buffer, Long.MAX_VALUE);

            reader.transferTo(proxyConnection.getOutputStream(), Long.MAX_VALUE);
        }

        catch(final IOException | RuntimeException exc) {

            if(connection.getAge() > 0) this.connectionsTracker.logException(exc);
        }

        if(buffer != null) super.connectionsTracker.releaseBuffer(BufferType.TCP_PROXY, buffer);
        super.connectionsTracker.removeConnection(connection);

        try {

            if(tcpTransmitter != null && !tcpTransmitter.join(ApplicationProperties.ACCEPTORS_SHUTDOWN_TIMEOUT)) {

                this.logger.warning("Timed-out while joining '" + tcpTransmitter.getName() + "'");
            }
        }

        catch(final InterruptedException _) {

            super.logger.error("Interrupted while joining, force quitting");
            Thread.currentThread().interrupt();
        }
    }

    ///..
    private void tcpProxyToClient(final Connection client, final Socket proxyConnection) {

        final byte[] buffer = super.connectionsTracker.aquireBuffer(BufferType.TCP_PROXY);

        try {

            final SocketReader reader = new SocketReader(proxyConnection.getInputStream(), buffer, Long.MAX_VALUE);
            reader.transferTo(client.getSocket().getOutputStream(), Long.MAX_VALUE);
        }

        catch(final IOException | RuntimeException exc) {

            if(client.getAge() > 0) this.connectionsTracker.logException(exc);
        }

        super.connectionsTracker.releaseBuffer(BufferType.TCP_PROXY, buffer);
    }

    ///..
    private Acceptor[] createAcceptors(final SSLContext sslContext, final Set<RawProxy> proxies) throws IOException {

        final Acceptor[] newTunnels = new Acceptor[proxies.size()];
        int i = 0;

        for(final RawProxy proxy : proxies) {

            final ServerSocket serverSocket = super.createServerSocket(sslContext, proxy.getListeningAddress(), proxy.isSsl());

            final Thread acceptorThread = GenericUtils.spawnVirtualThread(

                "gattos-lab-tcp-acceptor-task-" + i,
                () -> this.accept(serverSocket, proxy.getListeningAddress(), proxy.getDestinationAddress(), proxy.getKeepAliveDuration())
            );

            newTunnels[i++] = new Acceptor(serverSocket, acceptorThread);
        }

        return newTunnels;
    }

    ///
}
