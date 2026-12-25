package io.github.clamentos.gattoslab.observability.metrics;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.OneTimeCloseable;
import io.github.clamentos.gattoslab.datastructures.Siphon;
import io.github.clamentos.gattoslab.observability.database.ObservabilityDirectory;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
import io.github.clamentos.gattoslab.observability.metrics.entities.RequestMetricsEntity;
import io.github.clamentos.gattoslab.scheduling.BatchScheduler;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpExchange;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpHeader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

///
public final class RequestMetricsService extends OneTimeCloseable {

    ///
    private static final int SLEEP_NANOS = 100_000;

    ///.
    private final Logger logger;
    private final SquashingLogger squashingLogger;

    ///..
    private final Siphon<RequestMetricsEntity> primarySiphon;
    private final Siphon<RequestMetricsEntity> secondarySiphon;
    private final AtomicReference<Siphon<RequestMetricsEntity>> currentSiphonReference;

    ///..
    private final ObservabilityDirectory<RequestMetricsEntity> requestMetricsDirectory;

    ///..
    private final AtomicLong requestIdCounter;

    ///
    public RequestMetricsService(

        final ApplicationProperties applicationProperties,
        final BatchScheduler batchScheduler,
        final SquashingLogger squashingLogger,
        final ObservabilityDirectory<RequestMetricsEntity> requestMetricsDirectory
    ) {

        this.logger = new Logger();
        this.squashingLogger = squashingLogger;

        this.primarySiphon = new Siphon<>(

            RequestMetricsEntity.class,
            ApplicationProperties.REQUEST_METRICS_SIPHON_CAPACITY,
            RequestMetricsEntity::new,
            this::drainSiphonTask
        );

        this.secondarySiphon = new Siphon<>(

            RequestMetricsEntity.class,
            ApplicationProperties.REQUEST_METRICS_SIPHON_CAPACITY,
            RequestMetricsEntity::new,
            this::drainSiphonTask
        );

        this.currentSiphonReference = new AtomicReference<>(this.primarySiphon);
        this.requestMetricsDirectory = requestMetricsDirectory;
        this.requestIdCounter = new AtomicLong();

        batchScheduler.schedule(

            _ -> this.currentSiphonReference.get().drain(),
            "gattos-lab-metrics-drain-task",
            applicationProperties.getRequestMetricsDrainPoll()
        );
    }

    ///
    public void requestEnded(final HttpExchange exchange, final HttpStatus status) {

        if(exchange.isTracked()) return;

        if(exchange.getResponseStatus() != HttpStatus.TOO_MANY_REQUESTS) {

            int attempts = ApplicationProperties.MAX_OBSERVABILITY_POLL_ATTEMPTS;

            while(attempts > 0 && !this.currentSiphonReference.get().update(entity -> this.updateRequestMetrics(entity, exchange, status))) {

                GenericUtils.silentSleepNanos(SLEEP_NANOS);
                attempts--;
            }

            if(attempts == 0) {

                this.squashingLogger.warning(GenericUtils.composeMessageForSquash(

                    RequestMetricsService.class.getSimpleName() +
                    ".requestEndedInternal(...) timed out"
                ));
            }
        }

        exchange.setTracked(true);
    }

    ///.
    @Override
    protected void doClose() {

        this.logger.info("Begin shutdown...");
        this.currentSiphonReference.get().drain();
        this.logger.info("End shutdown");
    }

    ///.
    private void updateRequestMetrics(final RequestMetricsEntity requestMetricsEntity, final HttpExchange exchange, final HttpStatus status) {

        final long startTime = exchange.getStartTime();

        requestMetricsEntity.setId(this.requestIdCounter.getAndIncrement());
        requestMetricsEntity.setTimestamp(startTime);
        requestMetricsEntity.setLatency((int)(exchange.getEndTime() - startTime));
        requestMetricsEntity.setDomain(exchange.getDomain());
        requestMetricsEntity.setUri(exchange.getUri());
        requestMetricsEntity.setUserAgent(exchange.getRequestHeaders().get(HttpHeader.USER_AGENT));
        requestMetricsEntity.setUnknown(exchange.getResource() == null);
        requestMetricsEntity.setHttpStatus((short)status.getCode());
        requestMetricsEntity.setUriBad(exchange.isUriBad());
        requestMetricsEntity.setRemoteIpAddress(exchange.getClientRemoteAddress());
    }

    ///..
    private void drainSiphonTask(final List<RequestMetricsEntity> requestMetrics) {

        if(!requestMetrics.isEmpty()) {

            final Siphon<RequestMetricsEntity> previousSiphon;

            if(this.currentSiphonReference.compareAndSet(this.primarySiphon, this.secondarySiphon)) {

                previousSiphon = this.primarySiphon;
            }

            else {

                this.currentSiphonReference.set(this.primarySiphon);
                previousSiphon = this.secondarySiphon;
            }

            while(previousSiphon.isUpdating()) {

                GenericUtils.silentSleepNanos(100_000);
            }

            try {

                this.requestMetricsDirectory.write(requestMetrics);
            }

            catch(final IOException exc) {

                this.logger.error("Could not write to request metrics file", exc);
            }
        }
    }

    ///
}
