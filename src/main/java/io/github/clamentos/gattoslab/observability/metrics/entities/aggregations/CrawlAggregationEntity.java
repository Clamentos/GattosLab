package io.github.clamentos.gattoslab.observability.metrics.entities.aggregations;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.datastructures.interfaces.Streamable;

///..
import java.io.IOException;
import java.util.Set;
import java.util.TreeSet;

///..
import lombok.Getter;

///
@Getter

///
public final class CrawlAggregationEntity implements Streamable {

    ///
    private final String domain;
    private final String uri;
    private final Set<Short> statuses;

    ///..
    private long lastCalled;
    private int numberOfCalls;

    ///
    public CrawlAggregationEntity(final String domain, final String uri) {

        this.domain = domain;
        this.uri = uri;
        this.statuses = new TreeSet<>();
    }

    ///
    public void update(final long timestamp, final short status) {

        this.lastCalled = Math.max(this.lastCalled, timestamp);
        this.numberOfCalls++;
        this.statuses.add(status);
    }

    ///..
    @Override
    public void stream(final StreamWriter writer) throws IOException {

        writer.writeForObservability(this.domain);
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.writeForObservability(this.uri);
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Integer.toString(this.numberOfCalls));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.lastCalled));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);

        int remaining = statuses.size() - 1;

        for(final Short status : this.statuses) {

            writer.write(Short.toString(status));
            if(remaining-- > 0) writer.write(ApplicationProperties.ARRAY_SEPARATOR);
        }
    }

    ///
}
