package io.github.clamentos.gattoslab.server;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.OneTimeCloseable;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.server.components.connection.ConnectionsTracker;

///..
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;

///..
import javax.net.ServerSocketFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;

///
public abstract class Server extends OneTimeCloseable {

    ///
    protected final Logger logger;

    ///..
    protected final ConnectionsTracker connectionsTracker;

    ///
    protected Server(final Logger logger, final ConnectionsTracker connectionsTracker) {

        this.logger = logger;
        this.connectionsTracker = connectionsTracker;
    }

    ///
    protected ServerSocket createServerSocket(final SSLContext sslContext, final Pair<String, Integer> listeningAddress, final boolean isSslOverride)
    throws IOException {

        final int listeningPort = listeningAddress.getB();
        final boolean isSsl = listeningPort == 443 || listeningPort == 8443 || isSslOverride;
        final ServerSocketFactory serverSocketFactory = isSsl ? sslContext.getServerSocketFactory() : ServerSocketFactory.getDefault();

        this.logger.info("SSL for " + listeningAddress.getA() + ":" + listeningPort + " is " + isSsl);

        final ServerSocket serverSocket = serverSocketFactory.createServerSocket(

            listeningPort,
            ApplicationProperties.SERVER_SOCKET_ACCEPT_QUEUE_SIZE,
            InetAddress.ofLiteral(listeningAddress.getA())
        );

        if(serverSocket instanceof final SSLServerSocket casted) {

            casted.setEnabledProtocols(new String[] {"TLSv1.3"});
            casted.setEnabledCipherSuites(new String[] {"TLS_AES_256_GCM_SHA384", "TLS_AES_128_GCM_SHA256", "TLS_CHACHA20_POLY1305_SHA256"});
        }

        return serverSocket;
    }

    ///..
    protected void stopAcceptors(final Thread[] acceptors, final Duration timeout) throws InterruptedException {

        for(final Thread acceptor : acceptors) {

            final String name = acceptor.getName();

            this.logger.info("Joining '" + name + "'");
            acceptor.interrupt();

            if(!acceptor.join(timeout)) {

                this.logger.warning("Timed-out while joining '" + name + "'");
            }
        }
    }

    ///
}
