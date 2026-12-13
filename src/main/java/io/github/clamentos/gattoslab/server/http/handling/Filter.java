package io.github.clamentos.gattoslab.server.http.handling;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.configuration.components.HttpProxy;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.observability.ObservabilityService;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
import io.github.clamentos.gattoslab.scheduling.BatchScheduler;
import io.github.clamentos.gattoslab.security.SessionService;
import io.github.clamentos.gattoslab.security.components.SecurityFailure;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpExchange;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpHeader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpMethod;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.server.http.handling.components.MimeType;
import io.github.clamentos.gattoslab.server.http.handling.components.RateLimitEntry;
import io.github.clamentos.gattoslab.server.http.handling.components.resources.Resource;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

///
public final class Filter extends Responder {

    ///
    private static final String RATE_LIMITED_MESSAGE = "Rate limited";
    private static final String ILLEGAL_HOST_MESSAGE = "Unknown or blank Host header";
    private static final byte[] RATE_LIMITED_MESSAGE_BYTES = RATE_LIMITED_MESSAGE.getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] ILLEGAL_HOST_MESSAGE_BYTES = ILLEGAL_HOST_MESSAGE.getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] NOT_FOUND_MESSAGE_BYTES = "Not found".getBytes(StandardCharsets.ISO_8859_1);

    ///.
    private final SquashingLogger squashingLogger;

    ///..
    private final ResourceMappings resourceMappings;
    private final SessionService sessionService;

    ///..
    private final String[] illegalPathContains;
    private final Map<InetAddress, RateLimitEntry> rateLimitTracker;

    ///..
    private final Map<String, Map<HttpHeader, String>> corsHeaders;

    ///..
    private final int rateLimitAmount;
    private final int entryCounterStart;

    ///
    public Filter(

        final ObservabilityService observabilityService,
        final ApplicationProperties applicationProperties,
        final SquashingLogger squashingLogger,
        final ResourceMappings resourceMappings,
        final SessionService sessionService,
        final BatchScheduler batchScheduler
    ) {

        super(observabilityService);

        this.squashingLogger = squashingLogger;

        this.resourceMappings = resourceMappings;
        this.sessionService = sessionService;

        this.illegalPathContains = applicationProperties.getIllegalPathContains().stream().toArray(String[]::new);
        this.rateLimitTracker = new ConcurrentHashMap<>();

        this.corsHeaders = new HashMap<>();

        this.populateCorsHeaders(applicationProperties.getPublicAllowedOrigins());
        this.populateCorsHeaders(applicationProperties.getPrivateAllowedOrigins());

        this.rateLimitAmount = applicationProperties.getRateLimitAmount();

        this.entryCounterStart = (int)(ApplicationProperties.RATE_LIMIT_BLOCK_DURATION.toMillis() / batchScheduler.schedule(

            this::replenishTask,
            "gattos-lab-rate-limit-replenish-task",
            applicationProperties.getRateLimitReplenishCron()
        ));
    }

    ///
    public boolean filter(final HttpExchange exchange, final boolean isPrivate) {

        if(!this.doRateLimitFilter(exchange)) return false;
        final String uri = exchange.getUri();

        for(final String illegalElement : this.illegalPathContains) {

            if(uri.contains(illegalElement)) {

                exchange.setUriBad(true);
                break;
            }
        }

        final String host = exchange.getRequestHeaders().get(HttpHeader.HOST);

        final Pair<HttpProxy, Void> domainInformation = isPrivate ?

            this.resourceMappings.getPrivateDomainInformation(host) :
            this.resourceMappings.getPublicDomainInformation(host)
        ;

        if(domainInformation == null) {

            this.respondBadHost(exchange);
            return false;
        }

        final HttpProxy proxy = domainInformation.getA();

        exchange.setProxy(proxy);
        exchange.setDomain(host);

        if(proxy != null) {

            if(proxy.isAuthenticated()) return this.doAuth(exchange);
            else return true;
        }

        final Resource resource = isPrivate ? this.resourceMappings.getPrivate(host, uri) : this.resourceMappings.getPublic(host, uri);

        if(!this.checkFound(exchange, resource)) return false;
        if(isPrivate && resource.isAuthenticated()) return this.doAuth(exchange);

        return true;
    }

    ///.
    private boolean doRateLimitFilter(final HttpExchange exchange) {

        final RateLimitEntry rateLimitEntry = this.rateLimitTracker.computeIfAbsent(

            exchange.getClientRemoteAddress(),
            _ -> new RateLimitEntry(this.rateLimitAmount, this.entryCounterStart)
        );

        if(rateLimitEntry.isRateLimited()) {

            this.squashingLogger.warning(GenericUtils.composeMessageForSquash(RATE_LIMITED_MESSAGE, exchange));
            exchange.flagForClose();

            super.respond(

                exchange,
                HttpStatus.TOO_MANY_REQUESTS,
                ApplicationProperties.RETRY_AFTER_HEADERS,
                MimeType.TXT,
                RATE_LIMITED_MESSAGE_BYTES
            );

            return false;
        }

        return true;
    }

    ///..
    private void respondBadHost(final HttpExchange exchange) {

        this.squashingLogger.warning(GenericUtils.composeMessageForSquash(ILLEGAL_HOST_MESSAGE, exchange));

        exchange.flagForClose();
        super.respond(exchange, HttpStatus.BAD_REQUEST, MimeType.TXT, ILLEGAL_HOST_MESSAGE_BYTES);
    }

    ///..
    private boolean doAuth(final HttpExchange exchange) {

        final SecurityFailure securityFailure = this.sessionService.isAllowed(exchange);

        if(securityFailure != null) {

            super.respond(exchange, HttpStatus.SEE_OTHER, ApplicationProperties.LOGIN_REDIRECT_HEADERS);
            return false;
        }

        return true;
    }

    ///..
    private boolean checkFound(final HttpExchange exchange, final Resource resource) {

        if(resource == null) {

            super.respond(exchange, HttpStatus.NOT_FOUND, MimeType.TXT, NOT_FOUND_MESSAGE_BYTES);
            return false;
        }

        if(exchange.getMethod() == HttpMethod.OPTIONS) {

            final String origin = exchange.getRequestHeaders().get(HttpHeader.ORIGIN);
            final Map<HttpHeader, String> headers = this.corsHeaders.get(origin);

            super.respond(exchange, HttpStatus.NO_CONTENT, headers != null ? headers : ApplicationProperties.CORS_HEADERS);
            return false;
        }

        exchange.setResource(resource);
        return true;
    }

    ///..
    private void populateCorsHeaders(final Set<String> origins) {

        for(final String origin : origins) {

            final Map<HttpHeader, String> headers = new EnumMap<>(HttpHeader.class);

            headers.putAll(ApplicationProperties.CORS_HEADERS);
            headers.put(HttpHeader.ACCESS_CONTROL_ALLOW_ORIGIN, origin);

            this.corsHeaders.put(origin, headers);
        }
    }

    ///..
    private void replenishTask(final long now) {

        for(final Entry<InetAddress, RateLimitEntry> entry : this.rateLimitTracker.entrySet()) {

            if(entry.getValue().replenish(this.rateLimitAmount)) this.rateLimitTracker.remove(entry.getKey());
        }
    }

    ///
}
