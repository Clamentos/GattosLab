package io.github.clamentos.gattoslab.server.http.handling;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.configuration.components.HttpProxy;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.exceptions.ChartTooBigException;
import io.github.clamentos.gattoslab.exceptions.MalformedExchangeException;
import io.github.clamentos.gattoslab.observability.ObservabilityService;
import io.github.clamentos.gattoslab.security.SessionService;
import io.github.clamentos.gattoslab.security.components.SecurityFailure;
import io.github.clamentos.gattoslab.server.components.SocketReader;
import io.github.clamentos.gattoslab.server.components.connection.ConnectionsTracker;
import io.github.clamentos.gattoslab.server.components.connection.ProxyConnection;
import io.github.clamentos.gattoslab.server.http.handling.components.ChunkedResponseBodyCallback;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpExchange;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpHeader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.server.http.handling.components.MimeType;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.Api;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.Resource;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.StaticResource;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.EOFException;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.ParseException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.zip.GZIPOutputStream;

///
public final class Handler extends Responder {

    ///
    private final SessionService sessionService;
    private final ConnectionsTracker connectionsTracker;

    ///
    public Handler(final ObservabilityService observabilityService, final SessionService sessionService, final ConnectionsTracker connectionsTracker) {

        super(observabilityService);

        this.sessionService = sessionService;
        this.connectionsTracker = connectionsTracker;
    }

    ///
    public void handle(final HttpExchange exchange) {

        final HttpProxy proxy = exchange.getProxy();

        if(proxy != null) {

            this.handleProxy(exchange, proxy);
            return;
        }

        final Resource resource = exchange.getResource();

        if(resource instanceof final StaticResource staticResource) {

            this.handleWebsite(exchange, staticResource);
        }

        else {

            final Api api = (Api)resource;

            switch(api) {

                case LOGIN, LOGOUT, GET_SESSIONS: this.handleSession(exchange, api); break;
                case GET_LOGS, GET_REQUEST_METRICS, GET_SYSTEM_METRICS, GET_CRAWL_METRICS: this.handleObservability(exchange, api); break;
            }
        }
    }

    ///
    private void handleProxy(final HttpExchange exchange, final HttpProxy proxy) {

        try {

            ProxyConnection connection = exchange.getProxyConnection();

            if(connection == null) {

                connection = this.connectionsTracker.createProxyConnection(proxy);
                exchange.setProxyConnection(connection);
            }

            final SocketReader proxyReader = connection.getReader();
            final StreamWriter proxyWriter = connection.getWriter();
            final Map<HttpHeader, String> requestHeaders = exchange.getRequestHeaders();

            requestHeaders.put(HttpHeader.CONNECTION, "keep-alive");
            proxyWriter.write((exchange.getMethod().name() + " " + exchange.getUri() + " HTTP/1.1\r\n"));

            for(final Entry<HttpHeader, String> header : requestHeaders.entrySet()) {

                proxyWriter.write(header.getKey().getResponseValue());
                proxyWriter.write(header.getValue().getBytes(StandardCharsets.ISO_8859_1));
                proxyWriter.write(GenericUtils.NEW_LINE_BYTES);
            }

            proxyWriter.write(GenericUtils.NEW_LINE_BYTES);
            final String transferEncoding = requestHeaders.get(HttpHeader.TRANSFER_ENCODING);

            if(transferEncoding != null && transferEncoding.contains("chunked")) {

                exchange.getReader().transferToChunked(proxyWriter);
            }

            else {

                final String requestBodyLength = requestHeaders.get(HttpHeader.CONTENT_LENGTH);
                final int requestLength = requestBodyLength != null && !requestBodyLength.isEmpty() ? Integer.parseInt(requestBodyLength) : 0;

                exchange.getReader().transferTo(proxyWriter, requestLength);
            }

            final MutableString lineBuffer = new MutableString(256);
            proxyReader.readLine(lineBuffer);

            final String responseLine = lineBuffer.toString();
            final Map<HttpHeader, String> responseHeaders = new EnumMap<>(HttpHeader.class);

            proxyReader.readLine(lineBuffer);

            while(!lineBuffer.isEmpty()) {

                final String[] headerSplits = GenericUtils.splitHeader(lineBuffer);
                final HttpHeader header = HttpHeader.decode(headerSplits[0]);

                if(header != null) responseHeaders.put(header, headerSplits[1]);
                proxyReader.readLine(lineBuffer);
            }

            super.respondForProxy(exchange, responseLine, responseHeaders, proxyReader);

            final String connectionStatus = responseHeaders.get(HttpHeader.CONNECTION);
            if("close".equals(connectionStatus)) exchange.flagForClose();
        }

        catch(final IOException exc) {

            exchange.flagForClose();

            if(exc instanceof MalformedExchangeException) {

                super.respond(

                    exchange,
                    HttpStatus.UNPROCESSABLE,
                    Map.of(),
                    MimeType.TXT,
                    exc.getMessage().getBytes(StandardCharsets.ISO_8859_1)
                );
            }

            else if(!(exc instanceof EOFException)) super.respond(exchange, HttpStatus.SERVICE_UNAVAILABLE);
            else this.observabilityService.requestPartiallyEnded(exchange);
        }
    }

    ///..
    private void handleWebsite(final HttpExchange exchange, final StaticResource resource) {

        if(this.rejectMethodNotAllowed(exchange, HttpMethod.GET)) return;

        final Path diskPath = resource.getDiskPath();
        final Map<HttpHeader, String> headers = resource.isCacheable() ? ApplicationProperties.GZIP_CACHE_HEADERS : ApplicationProperties.GZIP_HEADER;

        if(diskPath != null) {

            try(final InputStream rawDiskData = Files.newInputStream(diskPath)) {

                super.respond(exchange, HttpStatus.OK, headers, resource.getMimeType(),

                    (ChunkedResponseBodyCallback)writer -> {

                        try(final GZIPOutputStream compressor = new GZIPOutputStream(writer); rawDiskData) {

                            rawDiskData.transferTo(compressor);
                            compressor.finish();
                        }
                    }
                );
            }

            catch(final FileNotFoundException exc) {

                super.respond(exchange, HttpStatus.NOT_FOUND, MimeType.TXT, exc.toString().getBytes(StandardCharsets.ISO_8859_1));
            }

            catch(final IOException exc) {

                exchange.flagForClose();
                super.respond(exchange, HttpStatus.UNPROCESSABLE, MimeType.TXT, exc.toString().getBytes(StandardCharsets.ISO_8859_1));
            }
        }

        else {

            super.respond(exchange, HttpStatus.OK, headers, resource.getMimeType(), resource.getCspHeaderValue(), resource.getCompressedContent());
        }
    }

    ///..
    private void handleSession(final HttpExchange exchange, final Api api) {

        switch(api) {

            case LOGIN:

                if(this.rejectMethodNotAllowed(exchange, HttpMethod.POST)) return;

                final Pair<SecurityFailure, Long> loginResult = this.sessionService.login(exchange);
                final SecurityFailure securityFailure = loginResult.getA();

                if(securityFailure == null) {

                    super.respond(exchange, HttpStatus.OK, MimeType.TXT, Long.toString(loginResult.getB()).getBytes(StandardCharsets.ISO_8859_1));
                }

                else {

                    exchange.flagForClose();
                    super.respond(exchange, HttpStatus.UNAUTHORIZED, MimeType.TXT, securityFailure.getMessage());
                }

            return;

            case LOGOUT:

                if(this.rejectMethodNotAllowed(exchange, HttpMethod.DELETE)) return;

                this.sessionService.logout(exchange);
                super.respond(exchange, HttpStatus.OK, ApplicationProperties.CLEAR_SITE_DATA_HEADERS);

            return;

            case GET_SESSIONS:

                if(this.rejectMethodNotAllowed(exchange, HttpMethod.GET)) return;
                super.respond(exchange, HttpStatus.OK, MimeType.TXT, this.sessionService.getSessions());

            return;

            default: super.respond(exchange, HttpStatus.NOT_FOUND); return;
        }
    }

    ///..
    private void handleObservability(final HttpExchange exchange, final Api api) {

        if(this.rejectMethodNotAllowed(exchange, HttpMethod.GET)) return;

        try {

            switch(api) {

                case GET_LOGS: super.respond(exchange, HttpStatus.OK, MimeType.TXT, super.observabilityService.getLogs(exchange)); return;

                case GET_REQUEST_METRICS:

                    super.respond(exchange, HttpStatus.OK, MimeType.JSON, super.observabilityService.getRequestMetrics(exchange));

                return;

                case GET_SYSTEM_METRICS:

                    super.respond(exchange, HttpStatus.OK, MimeType.JSON, super.observabilityService.getSystemMetrics(exchange));

                return;

                case GET_CRAWL_METRICS:

                    super.respond(exchange, HttpStatus.OK, MimeType.TXT, super.observabilityService.getCrawlMetrics(exchange));

                return;

                default: super.respond(exchange, HttpStatus.NOT_FOUND); return;
            }
        }

        catch(final ChartTooBigException | IOException | ParseException exc) {

            exchange.flagForClose();

            final HttpStatus status = exc instanceof IOException ? HttpStatus.UNPROCESSABLE : HttpStatus.BAD_REQUEST;
            super.respond(exchange, status, MimeType.TXT, exc.toString().getBytes(StandardCharsets.ISO_8859_1));
        }
    }

    ///..
    private boolean rejectMethodNotAllowed(final HttpExchange exchange, final HttpMethod method) {

        if(exchange.getMethod() != method) {

            exchange.flagForClose();
            super.respond(exchange, HttpStatus.METHOD_NOT_ALLOWED, MimeType.TXT, method.getMessage());

            return true;
        }

        return false;
    }

    ///
}
