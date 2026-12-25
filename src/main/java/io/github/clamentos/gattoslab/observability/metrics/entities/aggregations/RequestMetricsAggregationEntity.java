package io.github.clamentos.gattoslab.observability.metrics.entities.aggregations;

///
import lombok.Getter;

///
@Getter

///
public final class RequestMetricsAggregationEntity {

    ///
    private int count;
    private long latencySum;

    ///
    public void update(final int latency) {

        this.count++;
        this.latencySum += latency;
    }

    ///
}
