package io.github.clamentos.gattoslab.server.components.connection;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.configuration.components.HttpProxy;
import io.github.clamentos.gattoslab.configuration.components.RawProxy;
import io.github.clamentos.gattoslab.datastructures.BufferPool;
import io.github.clamentos.gattoslab.datastructures.FastAtomicCounter;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.exceptions.MalformedExchangeException;
import io.github.clamentos.gattoslab.exceptions.TransferTooBigException;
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
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

///..
import javax.net.ssl.SSLException;

///..
import lombok.Getter;

///
public final class ConnectionsTracker implements Closeable {

    ///
    private static final String SWEEPER_TASK_NAME = "gattos-lab-http-sweeper-task";
    private static final long SHUTDOWN_POOL_POLL_PERIOD = 100;

    ///.
    private final Logger logger;
    private final SquashingLogger squashingLogger;

    ///..
    private final Map<Thread, Connection> connections;
    private final Map<InetAddress, AtomicInteger> connectionsPerIp;

    ///..
    private final AtomicInteger connectionCounter;

    @Getter
    private final Map<Pair<String, Integer>, FastAtomicCounter> connectionOpenedEventCounters;

    @Getter
    private final Map<Pair<String, Integer>, FastAtomicCounter> connectionClosedEventCounters;

    ///..
    private final Map<BufferType, BufferPool> bufferPools;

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

        this.connectionOpenedEventCounters = new HashMap<>();
        this.connectionClosedEventCounters = new HashMap<>();

        for(final Pair<String, Integer> listeningAddress : this.gatherListeningInterfaces(applicationProperties)) {

            this.connectionOpenedEventCounters.put(listeningAddress, new FastAtomicCounter());
            this.connectionClosedEventCounters.put(listeningAddress, new FastAtomicCounter());
        }

        this.bufferPools = new EnumMap<>(BufferType.class);

        this.bufferPools.put(BufferType.HTTP_INPUT, new BufferPool(ApplicationProperties.HTTP_SERVER_INPUT_BUFFER_SIZE));
        this.bufferPools.put(BufferType.HTTP_OUTPUT, new BufferPool(ApplicationProperties.HTTP_SERVER_OUTPUT_BUFFER_SIZE));
        this.bufferPools.put(BufferType.HTTP_PROXY_INPUT, new BufferPool(ApplicationProperties.HTTP_PROXY_INPUT_BUFFER_SIZE));
        this.bufferPools.put(BufferType.HTTP_PROXY_OUTPUT, new BufferPool(ApplicationProperties.HTTP_PROXY_OUTPUT_BUFFER_SIZE));
        this.bufferPools.put(BufferType.TCP_PROXY, new BufferPool(ApplicationProperties.TCP_PROXY_IO_BUFFERS_SIZE));

        this.isClosed = new AtomicBoolean();

        this.socketSweeperPollPeriod = (int)ApplicationProperties.SOCKET_SWEEPER_POLL_PERIOD.toMillis();
        this.httpServerConnectionAge = (int)ApplicationProperties.HTTP_SERVER_KEEP_ALIVE_DURATION.toMillis() / this.socketSweeperPollPeriod;

        this.sweeperReference = new AtomicReference<>(GenericUtils.spawnVirtualThread(SWEEPER_TASK_NAME, this::sweepTask));
    }

    ///
    public Connection createConnection(final Socket client, final Pair<String, Integer> listeningAddress) {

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

        final Connection connection = new Connection(client, listeningAddress, clientAddress, this.httpServerConnectionAge);

        this.connections.put(Thread.currentThread(), connection);
        this.connectionOpenedEventCounters.get(listeningAddress).increment();

        return connection;
    }

    ///..
    public void removeConnection(final Connection connection) {

        this.closeConnection(connection);

        if(this.connections.remove(Thread.currentThread()) != null) {

            this.connectionCounter.decrementAndGet();
            this.connectionClosedEventCounters.get(connection.getListeningAddress()).increment();
        }

        final InetAddress clientAddress = ((InetSocketAddress)connection.getSocket().getRemoteSocketAddress()).getAddress();
        final AtomicInteger socketsPerIpCounter = this.connectionsPerIp.get(clientAddress);

        if(socketsPerIpCounter != null && socketsPerIpCounter.decrementAndGet() == 0) {

            this.connectionsPerIp.remove(clientAddress);
        }
    }

    ///..
    public ProxyConnection createProxyConnection(final HttpProxy proxy) throws IOException {

        return new ProxyConnection(proxy, this.aquireBuffer(BufferType.HTTP_PROXY_INPUT), this.aquireBuffer(BufferType.HTTP_PROXY_OUTPUT));
    }

    ///..
    public void closeProxyConnection(final ProxyConnection proxyConnection) {

        this.releaseBuffer(BufferType.HTTP_PROXY_INPUT, proxyConnection.getReader().getBuffer());
        this.releaseBuffer(BufferType.HTTP_PROXY_OUTPUT, proxyConnection.getWriter().getBuffer());

        this.closeConnection(proxyConnection);
    }

    ///..
    public byte[] aquireBuffer(final BufferType bufferType) {

        return this.bufferPools.get(bufferType).aquire();
    }

    ///..
    public void releaseBuffer(final BufferType bufferType, final byte[] buffer) {

        this.bufferPools.get(bufferType).release(buffer);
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
    public void logException(final Exception exc) {

        if(!(exc instanceof SocketTimeoutException) && !(exc instanceof SSLException) && !(exc instanceof EOFException)) {

            if(exc instanceof MalformedExchangeException || exc instanceof TransferTooBigException) {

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

                Thread.sleep(SHUTDOWN_POOL_POLL_PERIOD);
                timeBudget -= SHUTDOWN_POOL_POLL_PERIOD;
            }
        }

        catch(final InterruptedException _) {

            this.logger.error("Interrupted while joining, force quitting");
            Thread.currentThread().interrupt();
        }

        this.logger.info("Closing connections...");

        for(final Connection connection : this.connections.values()) {

            this.closeConnection(connection);
        }
    }

    ///..
    private Set<Pair<String, Integer>> gatherListeningInterfaces(final ApplicationProperties applicationProperties) {

        final Set<Pair<String, Integer>> listeningInterfaces = new HashSet<>();

        listeningInterfaces.addAll(applicationProperties.getPublicServers());
        listeningInterfaces.addAll(applicationProperties.getPrivateServers());

        listeningInterfaces.addAll(applicationProperties.getTcpServers()

            .stream()
            .map(RawProxy::getListeningAddress)
            .toList()
        );

        return listeningInterfaces;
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
        final long ioBufferPoolDurationMillis = ApplicationProperties.IO_BUFFER_POOL_DURATION.toMillis();

        long ioBufferPoolAge = 0;

        while(!this.isClosed.get()) {

            for(final Connection connection : this.connections.values()) {

                this.sweep(connection);
            }

            if(ioBufferPoolAge >= ioBufferPoolDurationMillis) {

                for(final BufferPool bufferPool : this.bufferPools.values()) {

                    bufferPool.clear();
                }

                ioBufferPoolAge = 0;
            }

            else {

                ioBufferPoolAge += sleepAmount;
            }

            GenericUtils.silentSleep(sleepAmount);
        }
    }

    ///
}
