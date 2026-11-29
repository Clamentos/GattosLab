package io.github.clamentos.gattoslab.server.components.connection;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.configuration.components.HttpProxy;
import io.github.clamentos.gattoslab.datastructures.FastAtomicCounter;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.exceptions.MalformedExchangeException;
import io.github.clamentos.gattoslab.exceptions.ReadTooBigException;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.Closeable;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.concurrent.locks.ReentrantLock;

///..
import javax.net.ssl.SSLException;

///
public final class ConnectionsTracker implements Closeable {

    ///
    private static final String SWEEPER_TASK_NAME = "gattos-lab-http-sweeper-task";
    private static final long POLL_PERIOD = 100;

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
    private final Map<String, AtomicReferenceArray<Pair<ReentrantLock, PooledConnection>>> httpProxyConnectionPools;

    ///..
    private final AtomicBoolean isClosed;
    private final AtomicReference<Thread> sweeperReference;

    ///..
    private final int socketSweeperPollPeriod;
    private final int httpServerConnectionAge;

    ///
    public ConnectionsTracker(final SquashingLogger squashingLogger, final ApplicationProperties applicationProperties) {

        this.logger = new Logger();
        this.squashingLogger = squashingLogger;

        this.connections = new ConcurrentHashMap<>();
        this.connectionsPerIp = new ConcurrentHashMap<>();

        this.connectionCounter = new AtomicInteger();
        this.connectionOpenedEventCounter = new FastAtomicCounter();
        this.connectionClosedEventCounter = new FastAtomicCounter();

        this.httpProxyConnectionPools = new HashMap<>();

        for(final HttpProxy httpProxy : applicationProperties.getHttpProxyServers()) {

            final AtomicReferenceArray<Pair<ReentrantLock, PooledConnection>> pool = new AtomicReferenceArray<>(

                ApplicationProperties.MAX_HTTP_PROXY_CONNECTION_POOL_SIZE
            );

            for(int i = 0; i < ApplicationProperties.MAX_HTTP_PROXY_CONNECTION_POOL_SIZE; i++) {

                pool.set(i, new Pair<>(new ReentrantLock(), null));
            }

            this.httpProxyConnectionPools.put(httpProxy.getDomain(), pool);
        }

        this.isClosed = new AtomicBoolean();
        this.sweeperReference = new AtomicReference<>(GenericUtils.spawnVirtualThread(SWEEPER_TASK_NAME, this::sweepTask));

        this.socketSweeperPollPeriod = (int)ApplicationProperties.SOCKET_SWEEPER_POLL_PERIOD.toMillis();
        this.httpServerConnectionAge = (int)ApplicationProperties.HTTP_SERVER_KEEP_ALIVE_DURATION.toMillis() / this.socketSweeperPollPeriod;
    }

    ///
    public Connection createConnection(final Socket client) {

        final int currentConnectionCount = this.connectionCounter.getAndUpdate(currentValue -> Math.min(

            currentValue + 1,
            ApplicationProperties.MAX_CLIENT_SOCKETS
        ));

        if(currentConnectionCount >= ApplicationProperties.MAX_CLIENT_SOCKETS) return null;
        final InetAddress clientAddress = ((InetSocketAddress)client.getRemoteSocketAddress()).getAddress();

        final int currentIpConnectionCount = this.connectionsPerIp.computeIfAbsent(clientAddress, _ -> new AtomicInteger()).getAndUpdate(current -> 

            Math.min(current + 1, ApplicationProperties.MAX_SOCKETS_PER_CLIENT_IP)
        );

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
    public PooledConnection getPooledHttpConnection(final HttpProxy httpProxy) throws IOException {

        final AtomicReferenceArray<Pair<ReentrantLock, PooledConnection>> pool = this.httpProxyConnectionPools.get(httpProxy.getDomain());
        final Pair<String, Integer> destinationAddress = httpProxy.getDestinationAddress();
        final int age = httpProxy.getKeepAliveDuration() / this.socketSweeperPollPeriod;
        final int length = pool.length();

        int index = (int)Thread.currentThread().threadId() % length;
        long timer = ApplicationProperties.PROXY_CONNECTION_POOL_AQUIRE_TIMEOUT.toMillis();

        while(timer > 0) {

            if(this.isClosed.get()) throw new IOException("Connection pool closed");

            for(int i = 0; i < length; i++) {

                final PooledConnection connection = this.getConnectionMaybe(pool, index, destinationAddress, age);
                if(connection != null) return connection;
            }

            GenericUtils.silentSleep(POLL_PERIOD);
            timer -= POLL_PERIOD;
        }

        throw new IOException("Connection pool timeout");
    }

    ///..
    public int getConnectionCount() {

        return this.connectionCounter.get();
    }

    ///..
    public int getIpCount() {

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
    public Pair<Integer, Integer> getHttpPoolMetrics() {

        final int[] counts = new int[2];

        for(final AtomicReferenceArray<Pair<ReentrantLock, PooledConnection>> pool : this.httpProxyConnectionPools.values()) {

            for(int i = 0; i < ApplicationProperties.MAX_HTTP_PROXY_CONNECTION_POOL_SIZE; i++) {

                final PooledConnection connection = pool.get(i).getB();

                if(connection != null) {

                    if(connection.getIsBusy().get()) counts[1]++;
                    else counts[0]++;
                }
            }
        }

        return new Pair<>(counts[0], counts[1]);
    }

    ///..
    public void logException(final Exception exc) {

        if(!(exc instanceof SocketTimeoutException) && !(exc instanceof SSLException)) {

            if(exc instanceof MalformedExchangeException || exc instanceof ReadTooBigException) {

                this.squashingLogger.warning(GenericUtils.composeMessageForSquash(exc.toString()));
            }

            else if(GenericUtils.isExceptionNotable(exc)) {

                this.logger.error("Uncaught exception", exc);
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

                Thread.sleep(POLL_PERIOD);
                timeBudget -= POLL_PERIOD;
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
    private void closeConnection(final Closeable connection) {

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
    private PooledConnection getConnectionMaybe(

        final AtomicReferenceArray<Pair<ReentrantLock, PooledConnection>> pool,
        final int index,
        final Pair<String, Integer> destination,
        final int keepAlive

    ) throws IOException {

        final Pair<ReentrantLock, PooledConnection> entry = pool.get(index);
        final PooledConnection connection = entry.getB();

        if(connection == null) {

            final ReentrantLock lock = entry.getA();
            lock.lock();

            if(entry.getB() == null) {

                try {

                    final PooledConnection newConnection = new PooledConnection(destination, index, keepAlive);
                    entry.setB(newConnection);

                    lock.unlock();
                    return newConnection;
                }

                catch(final IOException exc) {

                    lock.unlock();
                    throw exc;
                }
            }

            lock.unlock();
            return null;
        }

        if(connection.aquire()) {

            if(connection.getAge() <= 1 || !connection.isValid()) {

                this.closeConnection(connection);
                final PooledConnection newConnection = new PooledConnection(destination, index, keepAlive);
                entry.setB(newConnection);

                return newConnection;
            }

            return connection;
        }

        return null;
    }

    ///..
    private boolean sweep(final Connection connection) {

        if(connection.getAge() == 0) {

            if(connection instanceof PooledConnection) this.closeConnection(connection);
            else this.removeConnection(connection);

            return true;
        }

        connection.advanceAge();
        return false;
    }

    ///..
    private void sweepPool(final AtomicReferenceArray<Pair<ReentrantLock, PooledConnection>> pool) {

        final int length = pool.length();

        for(int i = 0; i < length; i++) {

            final Pair<ReentrantLock, PooledConnection> entry = pool.get(i);
            final PooledConnection connection = entry.getB();

            if(connection != null && this.sweep(connection)) {

                entry.setB(null);
            }
        }
    }

    ///..
    private void sweepTask() {

        final long sleepAmount = ApplicationProperties.SOCKET_SWEEPER_POLL_PERIOD.toMillis();

        while(!this.isClosed.get()) {

            for(final Connection connection : this.connections.values()) {

                this.sweep(connection);
            }

            for(final AtomicReferenceArray<Pair<ReentrantLock, PooledConnection>> pool : this.httpProxyConnectionPools.values()) {

                this.sweepPool(pool);
            }

            GenericUtils.silentSleep(sleepAmount);
        }
    }

    ///
}
