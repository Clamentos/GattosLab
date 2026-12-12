package io.github.clamentos.gattoslab.server.http;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.configuration.components.HttpProxy;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.exceptions.MalformedExchangeException;
import io.github.clamentos.gattoslab.exceptions.TransferTooBigException;
import io.github.clamentos.gattoslab.observability.ObservabilityService;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
import io.github.clamentos.gattoslab.server.Server;
import io.github.clamentos.gattoslab.server.components.Acceptor;
import io.github.clamentos.gattoslab.server.components.SocketReader;
import io.github.clamentos.gattoslab.server.components.connection.BufferType;
import io.github.clamentos.gattoslab.server.components.connection.Connection;
import io.github.clamentos.gattoslab.server.components.connection.ConnectionsTracker;
import io.github.clamentos.gattoslab.server.components.connection.ProxyConnection;
import io.github.clamentos.gattoslab.server.http.handling.Filter;
import io.github.clamentos.gattoslab.server.http.handling.Handler;
import io.github.clamentos.gattoslab.server.http.handling.components.HandlingMode;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpExchange;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpHeader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

///..
import javax.net.ssl.SSLContext;

///
public final class HttpServer extends Server {

    ///
    private static final byte[] RESPONSE_FOR_BAD_PROTOCOL = (

        new String(HttpStatus.HTTP_VERSION_NOT_SUPPORTED.getResponseValue()) +
        GenericUtils.headersToString(ApplicationProperties.CLOSE_CONNECTION_HEADER) +
        "\r\n"

    ).getBytes(StandardCharsets.ISO_8859_1);

    private static final byte[] RESPONSE_FOR_TOO_BIG = (

        new String(HttpStatus.CONTENT_TOO_LARGE.getResponseValue()) +
        GenericUtils.headersToString(ApplicationProperties.CLOSE_CONNECTION_HEADER) +
        "\r\n"

    ).getBytes(StandardCharsets.ISO_8859_1);

    ///.
    private final Acceptor[] siteAcceptors;
    private final Acceptor[] dashboardAcceptors;
    private final Acceptor[] privateProxyAcceptors;

    ///..
    private final ObservabilityService observabilityService;
    private final Filter filter;
    private final Handler handler;

    ///..
    private final int preliminaryTimeout;
    private final int keepAliveTimeout;

    ///
    public HttpServer(

        final SquashingLogger squashingLogger,
        final ConnectionsTracker connectionsTracker,
        final ApplicationProperties applicationProperties,
        final SSLContext sslContext,
        final ObservabilityService observabilityService,
        final Filter filter,
        final Handler handler

    ) throws IOException {

        super(new Logger(), squashingLogger, connectionsTracker);

        this.observabilityService = observabilityService;
        this.filter = filter;
        this.handler = handler;

        this.siteAcceptors = this.createAcceptors(sslContext, applicationProperties.getSiteServers(), HandlingMode.PUBLIC);
        this.dashboardAcceptors = this.createAcceptors(sslContext, applicationProperties.getDashboardServers(), HandlingMode.DASHBOARD);
        this.privateProxyAcceptors = this.createAcceptors(sslContext, applicationProperties.getHttpPrivateProxyServers());

        this.preliminaryTimeout = (int)ApplicationProperties.HTTP_SERVER_PRELIMINARY_READ_TIMEOUT.toMillis();
        this.keepAliveTimeout = (int)ApplicationProperties.HTTP_SERVER_KEEP_ALIVE_DURATION.toMillis();
    }

    ///
    @Override
    protected void doClose() {

        try {

            super.stopAcceptors(this.siteAcceptors, ApplicationProperties.ACCEPTORS_SHUTDOWN_TIMEOUT);
            super.stopAcceptors(this.dashboardAcceptors, ApplicationProperties.ACCEPTORS_SHUTDOWN_TIMEOUT);
            super.stopAcceptors(this.privateProxyAcceptors, ApplicationProperties.ACCEPTORS_SHUTDOWN_TIMEOUT);
        }

        catch(final InterruptedException _) {

            Thread.currentThread().interrupt();
            super.logger.error("Interrupted while closing, force quitting");
        }
    }

    ///.
    private void accept(final ServerSocket serverSocket, final HandlingMode handlingMode) {

        while(!super.isClosed.get()) {

            try {

                final Socket client = serverSocket.accept();
                GenericUtils.spawnVirtualThread("gattos-lab-http-handler", () -> this.handleConnection(client, handlingMode));
            }

            catch(final IOException | RuntimeException exc) {

                super.connectionsTracker.logException(exc);
            }
        }
    }

    ///..
    private void handleConnection(final Socket client, final HandlingMode handlingMode) {

        final Connection connection = this.connectionsTracker.createConnection(client);
        if(connection == null) return;

        final InetAddress remoteAddress = connection.getRemoteAddress();
        final int lingerAmount = (int)ApplicationProperties.SOCKET_LINGER_DURATION.toSeconds();

        final byte[] inputBuffer = this.connectionsTracker.aquireBuffer(BufferType.HTTP_INPUT);
        final byte[] outputBuffer = this.connectionsTracker.aquireBuffer(BufferType.HTTP_INPUT);

        StreamWriter writer = null;
        ProxyConnection proxyConnection = null;
        boolean doEnlargeReadTimeout = false;

        try {

            client.setSoLinger(lingerAmount > 0, lingerAmount);
            client.setTcpNoDelay(ApplicationProperties.SOCKET_TCP_NO_DELAY);
            client.setSoTimeout(this.preliminaryTimeout);

            final SocketReader reader = new SocketReader(client.getInputStream(), inputBuffer, ApplicationProperties.MAX_HTTP_SERVER_REQUEST_SIZE);

            writer = new StreamWriter(client.getOutputStream(), outputBuffer);
            final MutableString lineBuffer = new MutableString(256);

            while(connection.isValid()) {

                reader.readLine(lineBuffer);
                this.observabilityService.requestStarted();

                final HttpExchange exchange = this.parseRequest(remoteAddress, reader, writer, lineBuffer);
                exchange.setProxyConnection(proxyConnection);

                if(connection.getAge() <= 1) exchange.flagForClose();
                if(this.filter.filter(exchange, handlingMode)) this.handler.handle(exchange);

                final ProxyConnection proxyConnectionMaybe = exchange.getProxyConnection();
                if(proxyConnectionMaybe != null) proxyConnection = proxyConnectionMaybe;

                if(exchange.isDoForceClose()) {

                    if(proxyConnection != null) proxyConnection.close();
                    break;
                }

                final HttpStatus status = exchange.getResponseStatus();

                if(!doEnlargeReadTimeout && status != null && status.isSuccessfull()) {

                    client.setSoTimeout(this.keepAliveTimeout);
                    doEnlargeReadTimeout = true;
                }

                reader.resetAllowed();
            }
        }

        catch(final IOException | RuntimeException exc) {

            if(connection.getAge() > 0) {

                switch(exc) {

                    case final MalformedExchangeException mee -> this.respondError(writer, mee.getResponse());
                    case final TransferTooBigException _ -> this.respondError(writer, RESPONSE_FOR_TOO_BIG);

                    default -> this.connectionsTracker.logException(exc);
                }
            }
        }

        super.connectionsTracker.releaseBuffer(BufferType.HTTP_INPUT, inputBuffer);
        super.connectionsTracker.releaseBuffer(BufferType.HTTP_OUTPUT, outputBuffer);

        super.connectionsTracker.closeProxyConnection(proxyConnection);
        super.connectionsTracker.removeConnection(connection);
    }

    ///..
    private HttpExchange parseRequest(

        final InetAddress rawRemoteIpAddress,
        final SocketReader reader,
        final StreamWriter writer,
        final MutableString lineBuffer

    ) throws IOException {

        final List<String> firstLineSplits = GenericUtils.fastSplit(lineBuffer, ' ');

        if(firstLineSplits.size() != 3) throw new MalformedExchangeException("Bad first line", GenericUtils.RESPONSE_FOR_MALFORMED);
        if(!"HTTP/1.1".equals(firstLineSplits.get(2))) throw new MalformedExchangeException("Protocol not HTTP/1.1", RESPONSE_FOR_BAD_PROTOCOL);

        final String uri = firstLineSplits.get(1);
        if(uri.isEmpty() || uri.charAt(0) != '/') throw new MalformedExchangeException("URI must start with /", GenericUtils.RESPONSE_FOR_MALFORMED);

        final Map<HttpHeader, String> headers = new EnumMap<>(HttpHeader.class);
        reader.readLine(lineBuffer);

        while(!lineBuffer.isEmpty()) {

            final String[] headerSplits = GenericUtils.splitHeader(lineBuffer);
            final HttpHeader header = HttpHeader.decode(headerSplits[0]);

            if(header != null) headers.put(header, headerSplits[1]);
            reader.readLine(lineBuffer);
        }

        return new HttpExchange(rawRemoteIpAddress, HttpMethod.decode(firstLineSplits.get(0)), firstLineSplits.get(1), headers, reader, writer);
    }

    ///..
    private void respondError(final StreamWriter writer, final byte[] message) {

        try {

            writer.write(message);
            writer.flush();
        }

        catch(final IOException exc) {

            this.connectionsTracker.logException(exc);
        }
    }

    ///..
    private Acceptor[] createAcceptors(final SSLContext sslContext, final Set<Pair<String, Integer>> servers, final HandlingMode handlingMode)
    throws IOException {

        final Acceptor[] acceptors = new Acceptor[servers.size()];
        int i = 0;

        for(final Pair<String, Integer> server : servers) {

            final ServerSocket serverSocket = super.createServerSocket(sslContext, server, false);

            final Thread acceptorThread = GenericUtils.spawnVirtualThread(

                "gattos-lab-" + handlingMode + "-acceptor-task-" + i,
                () -> this.accept(serverSocket, handlingMode)
            );

            acceptors[i] = new Acceptor(serverSocket, acceptorThread);
            i++;
        }

        return acceptors;
    }

    ///..
    private Acceptor[] createAcceptors(final SSLContext sslContext, final Set<HttpProxy> servers) throws IOException {

        final Acceptor[] acceptors = new Acceptor[servers.size()];
        int i = 0;

        for(final HttpProxy server : servers) {

            final ServerSocket serverSocket = super.createServerSocket(sslContext, server.getListeningAddress(), false);

            final Thread acceptorThread = GenericUtils.spawnVirtualThread(

                "gattos-lab-" + HandlingMode.PRIVATE_PROXY + "-acceptor-task-" + i,
                () -> this.accept(serverSocket, HandlingMode.PRIVATE_PROXY)
            );

            acceptors[i] = new Acceptor(serverSocket, acceptorThread);
            i++;
        }

        return acceptors;
    }

    ///
}
