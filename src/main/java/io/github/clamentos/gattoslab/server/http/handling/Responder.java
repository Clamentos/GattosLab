package io.github.clamentos.gattoslab.server.http.handling;

///
import io.github.clamentos.gattoslab.exceptions.HandlingException;
import io.github.clamentos.gattoslab.observability.ObservabilityService;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.server.components.SocketReader;
import io.github.clamentos.gattoslab.server.http.handling.components.ChunkedResponseBodyCallback;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpExchange;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpHeader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.server.http.handling.components.MimeType;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.util.Map;

///
public abstract class Responder {

    ///
    protected final Logger logger;

    ///..
    protected final ObservabilityService observabilityService;

    ///
    protected Responder(final ObservabilityService observabilityService) {

        this.logger = new Logger();
        this.observabilityService = observabilityService;
    }

    ///
    protected void respond(final HttpExchange exchange, final HttpStatus status) {

        this.respond(exchange, status, Map.of(), null, (byte[])null);
    }

    ///..
    protected void respond(final HttpExchange exchange, final HttpStatus status, final Map<HttpHeader, String> headersOverride) {

        this.respond(exchange, status, headersOverride, null, (byte[])null);
    }

    ///..
    protected void respond(final HttpExchange exchange, final HttpStatus status, final MimeType mimeType, final byte[] body) {

        this.respond(exchange, status, Map.of(), mimeType, body);
    }

    ///..
    protected void respond(

        final HttpExchange exchange,
        final HttpStatus status,
        final Map<HttpHeader, String> headersOverride,
        final MimeType mimeType,
        final byte[] body
    ) {

        this.respond(exchange, status, headersOverride, mimeType, null, (Object)body);
    }

    ///..
    protected void respond(

        final HttpExchange exchange,
        final HttpStatus status,
        final Map<HttpHeader, String> headersOverride,
        final MimeType mimeType,
        final String cspPolicy,
        final byte[] body
    ) {

        this.respond(exchange, status, headersOverride, mimeType, cspPolicy, (Object)body);
    }

    ///..
    protected void respond(final HttpExchange exchange, final HttpStatus status, final MimeType mimeType, final ChunkedResponseBodyCallback body) {

        this.respond(exchange, status, Map.of(), mimeType, body);
    }

    ///..
    protected void respond(

        final HttpExchange exchange,
        final HttpStatus status,
        final Map<HttpHeader, String> headersOverride,
        final MimeType mimeType,
        final ChunkedResponseBodyCallback body
    ) {

        this.respond(exchange, status, headersOverride, mimeType, null, body);
    }

    ///..
    protected void respondForProxy(

        final HttpExchange exchange,
        final CharSequence responseLine,
        final Map<HttpHeader, String> headersOverride,
        final SocketReader proxyReader
    ) {

        try {

            exchange.respondForProxy(responseLine, headersOverride, proxyReader);
            this.observabilityService.requestEnded(exchange);
        }

        catch(final HandlingException | IOException exc) {

            this.handleException(exchange, exc);
        }
    }

    ///..
    private void respond(

        final HttpExchange exchange,
        final HttpStatus status,
        final Map<HttpHeader, String> headersOverride,
        final MimeType mimeType,
        final String cspPolicy,
        final Object body
    ) {

        try {

            exchange.respond(status, headersOverride, mimeType, cspPolicy, body);
            this.observabilityService.requestEnded(exchange);
        }

        catch(final IOException exc) {

            this.handleException(exchange, exc);
        }
    }

    ///..
    private void handleException(final HttpExchange exchange, final Exception exc) {

        if(GenericUtils.isExceptionNotable(exc)) this.logger.error("Could not respond", exc);

        exchange.flagForClose();
        this.observabilityService.requestPartiallyEnded(exchange);
    }

    ///
}
