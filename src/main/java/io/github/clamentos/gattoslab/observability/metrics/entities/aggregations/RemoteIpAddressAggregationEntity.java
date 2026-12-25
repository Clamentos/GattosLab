package io.github.clamentos.gattoslab.observability.metrics.entities.aggregations;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.datastructures.interfaces.Streamable;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.net.InetAddress;

///..
import lombok.Getter;

///
@Getter

///
public final class RemoteIpAddressAggregationEntity implements Streamable {

    ///
    private final InetAddress remoteIpAddress;

    ///..
    private long lastSeen;
    private int numberOfCalls;

    ///
    public RemoteIpAddressAggregationEntity(final InetAddress remoteIpAddress) {

        this.remoteIpAddress = remoteIpAddress;
    }

    ///
    public void update(final long timestamp) {

        this.lastSeen = Math.max(this.lastSeen, timestamp);
        this.numberOfCalls++;
    }

    ///..
    @Override
    public void stream(final StreamWriter writer) throws IOException {

        GenericUtils.stream(this.remoteIpAddress, writer);
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Integer.toString(this.numberOfCalls));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.lastSeen));
    }

    ///
}
