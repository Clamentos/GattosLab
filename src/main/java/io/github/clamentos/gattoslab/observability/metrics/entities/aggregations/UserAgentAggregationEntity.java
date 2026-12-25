package io.github.clamentos.gattoslab.observability.metrics.entities.aggregations;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.datastructures.interfaces.Streamable;

///..
import java.io.IOException;

///..
import lombok.Getter;

///
@Getter

///
public final class UserAgentAggregationEntity implements Streamable {

    ///
    private final String userAgent;

    ///..
    private long lastSeen;
    private int numberOfCalls;

    ///
    public UserAgentAggregationEntity(final String userAgent) {

        this.userAgent = userAgent;
    }

    ///
    public void update(final long timestamp) {

        this.lastSeen = Math.max(this.lastSeen, timestamp);
        this.numberOfCalls++;
    }

    ///..
    @Override
    public void stream(final StreamWriter writer) throws IOException {

        writer.writeForObservability(String.valueOf(this.userAgent));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Integer.toString(this.numberOfCalls));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.lastSeen));
    }

    ///
}
