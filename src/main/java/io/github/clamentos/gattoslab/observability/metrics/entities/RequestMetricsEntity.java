package io.github.clamentos.gattoslab.observability.metrics.entities;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.datastructures.interfaces.Entity;
import io.github.clamentos.gattoslab.datastructures.interfaces.Resettable;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.net.InetAddress;

///..
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

///
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter

///
public final class RequestMetricsEntity implements Resettable, Entity {

    ///
    private long id;
    private long timestamp;
    private int latency;
    private String domain;
    private String uri;
    private String userAgent;
    private boolean isUnknown;
    private short httpStatus;
    private boolean isUriBad;
    private InetAddress remoteIpAddress;

    ///..
    @Override
    public void reset() {

        this.domain = null;
        this.uri = null;
        this.userAgent = null;
        this.remoteIpAddress = null;
    }

    ///..
    @Override
    public void stream(final StreamWriter writer) throws IOException {

        writer.write(Long.toString(this.id));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.timestamp));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Integer.toString(this.latency));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(String.valueOf(this.domain));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.writeForObservability(this.uri);
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.writeForObservability(String.valueOf(this.userAgent));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(this.isUnknown ? 'Y' : 'N');
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Short.toString(this.httpStatus));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(this.isUriBad ? 'Y' : 'N');
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        GenericUtils.stream(this.remoteIpAddress, writer);
    }

    ///
}
