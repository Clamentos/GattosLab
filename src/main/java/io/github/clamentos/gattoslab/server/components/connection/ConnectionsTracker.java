package io.github.clamentos.gattoslab.server.components.connection;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.FastAtomicCounter;
import io.github.clamentos.gattoslab.exceptions.MalformedExchangeException;
import io.github.clamentos.gattoslab.exceptions.ReadTooBigException;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

///..
import javax.net.ssl.SSLException;

///
public final class ConnectionsTracker implements Closeable {

    ///
    private static final String SWEEPER_TASK_NAME = "gattos-lab-http-sweeper-task";
    private static final long POOL_POLL_PERIOD = 100;

    ///.
    private final Logger logger;
    private final SquashingLogger squashingLogger;

    ///..
    private final Map<Thread, Connection> connections;
    private final Map<InetAddress, AtomicInteger> connectionsPerIp;

    ///..
    private final AtomicInteger connectionCounter;
    private final FastAtomicCounter connectionOpenedEventCounter;
    private final FastAtomicCounter connectionClosedEventCounter;

    ///..
    private final AtomicReference<Thread> sweeperReference;
    private final AtomicBoolean isClosed;

    ///..
    private final int socketSweeperPollPeriod;
    private final int httpServerConnectionAge;

    ///
    public ConnectionsTracker(final SquashingLogger squashingLogger) {

        this.logger = new Logger();
        this.squashingLogger = squashingLogger;

        this.connections = new ConcurrentHashMap<>();
        this.connectionsPerIp = new ConcurrentHashMap<>();

        this.connectionCounter = new AtomicInteger();
        this.connectionOpenedEventCounter = new FastAtomicCounter();
        this.connectionClosedEventCounter = new FastAtomicCounter();

        this.sweeperReference = new AtomicReference<>(GenericUtils.spawnVirtualThread(SWEEPER_TASK_NAME, this::sweepTask));
        this.isClosed = new AtomicBoolean();

        this.socketSweeperPollPeriod = (int)ApplicationProperties.SOCKET_SWEEPER_POLL_PERIOD.toMillis();
        this.httpServerConnectionAge = (int)ApplicationProperties.HTTP_SERVER_KEEP_ALIVE_DURATION.toMillis() / this.socketSweeperPollPeriod;
    }

    ///
    public Connection createConnection(final Socket client) {

        final int currentConnectionCount = this.connectionCounter.getAndUpdate(currentValue -> Math.min(

            currentValue + 1,
            ApplicationProperties.MAX_CLIENT_SOCKETS
        ));

        if(currentConnectionCount >= ApplicationProperties.MAX_CLIENT_SOCKETS) {

            this.closeConnection(client);
            return null;
        }

        final InetAddress clientAddress = ((InetSocketAddress)client.getRemoteSocketAddress()).getAddress();

        final int currentIpConnectionCount = this.connectionsPerIp

            .computeIfAbsent(clientAddress, _ -> new AtomicInteger())
            .getAndUpdate(currentValue -> Math.min(currentValue + 1, ApplicationProperties.MAX_SOCKETS_PER_CLIENT_IP))
        ;

        if(currentIpConnectionCount >= ApplicationProperties.MAX_SOCKETS_PER_CLIENT_IP) {

            this.connectionCounter.decrementAndGet();
            this.closeConnection(client);

            return null;
        }

        final Connection connection = new Connection(client, clientAddress, this.httpServerConnectionAge);

        this.connections.put(Thread.currentThread(), connection);
        this.connectionOpenedEventCounter.increment();

        return connection;
    }

    ///..
    public void removeConnection(final Connection connection) {

        this.closeConnection(connection);

        if(this.connections.remove(Thread.currentThread()) != null) {

            this.connectionCounter.decrementAndGet();
            this.connectionClosedEventCounter.increment();
        }

        final InetAddress clientRemoteAddress = ((InetSocketAddress)connection.getSocket().getRemoteSocketAddress()).getAddress();
        final AtomicInteger socketsPerIpCounter = this.connectionsPerIp.get(clientRemoteAddress);

        if(socketsPerIpCounter != null && socketsPerIpCounter.decrementAndGet() == 0) {

            this.connectionsPerIp.remove(clientRemoteAddress);
        }
    }

    ///..
    public int getConnectionCount() {

        return this.connectionCounter.get();
    }

    ///..
    public int getConnectedIpCount() {

        return this.connectionsPerIp.size();
    }

    ///..
    public long getConnectionOpenedEventCount() {

        return this.connectionOpenedEventCounter.get();
    }

    ///..
    public long getConnectionClosedEventCount() {

        return this.connectionClosedEventCounter.get();
    }

    ///..
    public void logException(final Exception exc) {

        if(!(exc instanceof SocketTimeoutException) && !(exc instanceof SSLException) && !(exc instanceof EOFException)) {

            if(exc instanceof MalformedExchangeException || exc instanceof ReadTooBigException) {

                this.squashingLogger.warning(GenericUtils.composeMessageForSquash(exc.toString()));
            }

            else if(GenericUtils.isExceptionNotable(exc)) {

                this.logger.error("Uncaught exception", exc);
            }
        }
    }

    ///..
    public void closeConnection(final Closeable connection) {

        if(connection != null) {

            try {

                connection.close();
            }

            catch(final IOException exc) {

                this.logException(exc);
            }
        }
    }

    ///..
    public void reset() {

        if(this.isClosed.compareAndSet(false, true)) {

            this.logger.info("Begin reset...");

            this.doClose();
            this.isClosed.set(false);
            this.sweeperReference.set(GenericUtils.spawnVirtualThread(SWEEPER_TASK_NAME, this::sweepTask));

            this.logger.info("End reset");
        }
    }

    ///..
    @Override
    public void close() throws IOException {

        if(this.isClosed.compareAndSet(false, true)) {

            this.logger.info("Begin shutdown...");
            this.doClose();
            this.logger.info("End shutdown");
        }
    }

    ///.
    private void doClose() {

        final Thread sweeper = this.sweeperReference.get();
        final String sweeperName = sweeper.getName();

        try {

            this.logger.info("Joining '" + sweeperName + "'");
            sweeper.interrupt();

            if(!sweeper.join(ApplicationProperties.CONNECTIONS_TRACKER_SHUTDOWN_TIMEOUT)) {

                this.logger.warning("Timed-out while joining '" + sweeperName + "'");
            }

            this.logger.info("Waiting for connections to finish...");
            long timeBudget = ApplicationProperties.CONNECTIONS_TRACKER_SHUTDOWN_TIMEOUT.toMillis();

            while(this.connectionCounter.get() > 0 && timeBudget > 0) {

                Thread.sleep(POOL_POLL_PERIOD);
                timeBudget -= POOL_POLL_PERIOD;
            }
        }

        catch(final InterruptedException _) {

            Thread.currentThread().interrupt();
            this.logger.error("Interrupted while joining, force quitting");
        }

        this.logger.info("Closing connections...");

        for(final Connection connection : this.connections.values()) {

            this.closeConnection(connection);
        }
    }

    ///..
    private boolean sweep(final Connection connection) {

        if(connection.getAge() == 0) {

            this.removeConnection(connection);
            return true;
        }

        connection.advanceAge();
        return false;
    }

    ///..
    private void sweepTask() {

        final long sleepAmount = ApplicationProperties.SOCKET_SWEEPER_POLL_PERIOD.toMillis();

        while(!this.isClosed.get()) {

            for(final Connection connection : this.connections.values()) {

                this.sweep(connection);
            }

            GenericUtils.silentSleep(sleepAmount);
        }
    }

    ///
}
