package io.github.clamentos.gattoslab.server.http;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.exceptions.MalformedExchangeException;
import io.github.clamentos.gattoslab.exceptions.ReadTooBigException;
import io.github.clamentos.gattoslab.observability.ObservabilityService;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
import io.github.clamentos.gattoslab.server.Server;
import io.github.clamentos.gattoslab.server.components.Acceptor;
import io.github.clamentos.gattoslab.server.components.SocketReader;
import io.github.clamentos.gattoslab.server.components.connection.Connection;
import io.github.clamentos.gattoslab.server.components.connection.ConnectionsTracker;
import io.github.clamentos.gattoslab.server.http.exchange.Filter;
import io.github.clamentos.gattoslab.server.http.exchange.Handler;
import io.github.clamentos.gattoslab.server.http.exchange.components.HttpExchange;
import io.github.clamentos.gattoslab.server.http.exchange.components.HttpHeader;
import io.github.clamentos.gattoslab.server.http.exchange.components.HttpMethod;
import io.github.clamentos.gattoslab.server.http.exchange.components.HttpStatus;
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
import java.util.Map.Entry;

///..
import javax.net.ServerSocketFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;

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

        this.siteAcceptors = this.createAcceptors(sslContext, applicationProperties.getSiteServers(), false);
        this.dashboardAcceptors = this.createAcceptors(sslContext, applicationProperties.getDashboardServers(), true);

        this.preliminaryTimeout = (int)ApplicationProperties.HTTP_SERVER_PRELIMINARY_READ_TIMEOUT.toMillis();
        this.keepAliveTimeout = (int)ApplicationProperties.HTTP_SERVER_KEEP_ALIVE_DURATION.toMillis();
    }

    ///
    @Override
    protected void doClose() {

        try {

            super.stopAcceptors(this.siteAcceptors, ApplicationProperties.ACCEPTORS_SHUTDOWN_TIMEOUT);
            super.stopAcceptors(this.dashboardAcceptors, ApplicationProperties.ACCEPTORS_SHUTDOWN_TIMEOUT);
        }

        catch(final InterruptedException _) {

            Thread.currentThread().interrupt();
            super.logger.error("Interrupted while closing, force quitting");
        }
    }

    ///.
    private void accept(final ServerSocket serverSocket, final boolean isDashboard) {

        while(!super.isClosed.get()) {

            try {

                final Socket client = serverSocket.accept();
                GenericUtils.spawnVirtualThread("gattos-lab-http-handler", () -> this.handleConnection(client, isDashboard));
            }

            catch(final IOException | RuntimeException exc) {

                super.connectionsTracker.logException(exc);
            }
        }
    }

    ///..
    private void handleConnection(final Socket client, final boolean isDashboard) {

        final Connection connection = this.connectionsTracker.createConnection(client);
        if(connection == null) return;

        final InetAddress remoteAddress = connection.getRemoteAddress();
        final int lingerAmount = (int)ApplicationProperties.SOCKET_LINGER_DURATION.toSeconds();

        StreamWriter writer = null;
        boolean doEnlargeReadTimeout = false;

        try {

            client.setSoLinger(lingerAmount > 0, lingerAmount);
            client.setTcpNoDelay(ApplicationProperties.SOCKET_TCP_NO_DELAY);
            client.setSoTimeout(this.preliminaryTimeout);

            final SocketReader reader = new SocketReader(

                client.getInputStream(),
                ApplicationProperties.HTTP_SERVER_INPUT_BUFFER_SIZE,
                ApplicationProperties.MAX_HTTP_SERVER_REQUEST_SIZE
            );

            writer = new StreamWriter(client.getOutputStream(), ApplicationProperties.HTTP_SERVER_OUTPUT_BUFFER_SIZE);
            final MutableString lineBuffer = new MutableString(256);

            while(connection.isValid() && reader.readLine(lineBuffer)) {

                this.observabilityService.requestStarted();
                final HttpExchange exchange = this.parseRequest(remoteAddress, reader, writer, lineBuffer);

                if(connection.getAge() <= 1) exchange.flagForClose();
                if(this.filter.filter(exchange, isDashboard)) this.handler.handle(exchange);
                if(exchange.isDoForceClose()) break;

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
                    case final ReadTooBigException _ -> this.respondError(writer, RESPONSE_FOR_TOO_BIG);

                    default -> this.connectionsTracker.logException(exc);
                }
            }
        }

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

        while(reader.readLine(lineBuffer) && !lineBuffer.isEmpty()) {

            final String[] headerSplits = GenericUtils.splitHeader(lineBuffer);
            final HttpHeader header = HttpHeader.decode(headerSplits[0]);

            if(header != null) headers.put(header, headerSplits[1]);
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
    private Acceptor[] createAcceptors(final SSLContext sslContext, final Map<String, Integer> servers, final boolean isDashboard)
    throws IOException {

        final Acceptor[] acceptors = new Acceptor[servers.size()];
        int i = 0;

        for(final Entry<String, Integer> server : servers.entrySet()) {

            final String address = server.getKey();
            final int port = server.getValue();
            final boolean isSsl = port == 443 || port == 8443;
            final ServerSocketFactory serverSocketFactory = isSsl ? sslContext.getServerSocketFactory() : ServerSocketFactory.getDefault();

            super.logger.info("SSL for " + address + ":" + port + " is " + isSsl);

            final ServerSocket serverSocket = serverSocketFactory.createServerSocket(

                port,
                ApplicationProperties.SERVER_SOCKET_ACCEPT_QUEUE_SIZE,
                InetAddress.ofLiteral(address)
            );

            if(serverSocket instanceof final SSLServerSocket casted) {

                casted.setEnabledProtocols(new String[] {"TLSv1.3"});

                casted.setEnabledCipherSuites(new String[] {

                    "TLS_AES_256_GCM_SHA384",
                    "TLS_AES_128_GCM_SHA256",
                    "TLS_CHACHA20_POLY1305_SHA256"
                });
            }

            final Thread acceptorThread = GenericUtils.spawnVirtualThread(

                "gattos-lab-" + (isDashboard ? "dashboard" : "site") + "-acceptor-task-" + i,
                () -> this.accept(serverSocket, isDashboard)
            );

            acceptors[i] = new Acceptor(serverSocket, acceptorThread);
            i++;
        }

        return acceptors;
    }

    ///
}
