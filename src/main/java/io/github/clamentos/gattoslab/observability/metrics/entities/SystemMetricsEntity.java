package io.github.clamentos.gattoslab.observability.metrics.entities;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.datastructures.interfaces.Entity;

///..
import java.io.IOException;
import java.util.List;

///..
import lombok.AllArgsConstructor;
import lombok.Getter;

///
@AllArgsConstructor
@Getter

///
public final class SystemMetricsEntity implements Entity {

    ///
    private final long timestamp;
    private final long platformThreads;
    private final long classesLoaded;
    private final long sockets;
    private final long connectedIps;
    private final long fileReads;
    private final long fileWrites;
    private final long socketReads;
    private final long socketWrites;
    private final long gcCounts;
    private final long gcPauseMilliseconds;
    private final long cpuLoadJvmUser;
    private final long cpuLoadJvmSystem;
    private final long cpuLoadMachineTotal;
    private final long systemMemoryUsed;
    private final long metaSpaceUsed;
    private final long heapUsed;
    private final long storageUsed;
    private final long requestMetricsEquilibrium;

    ///..
    private final List<Pair<Integer, Integer>> socketsOpened;
    private final List<Pair<Integer, Integer>> socketsClosed;

    ///
    @Override
    public void stream(final StreamWriter writer) throws IOException {

        writer.write(Long.toString(this.timestamp));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.platformThreads));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.classesLoaded));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.sockets));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.connectedIps));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.fileReads));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.fileWrites));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.socketReads));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.socketWrites));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.gcCounts));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.gcPauseMilliseconds));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.cpuLoadJvmUser));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.cpuLoadJvmSystem));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.cpuLoadMachineTotal));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.systemMemoryUsed));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.metaSpaceUsed));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.heapUsed));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.storageUsed));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.requestMetricsEquilibrium));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);

        this.writeSocketsCount(this.socketsOpened, writer);
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        this.writeSocketsCount(this.socketsClosed, writer);
    }

    ///.
    private void writeSocketsCount(final List<Pair<Integer, Integer>> socketsCount, final StreamWriter writer) throws IOException {

        final int length = socketsCount.size();

        for(int i = 0; i < length; i++) {

            final Pair<Integer, Integer> count = socketsCount.get(i);

            writer.write(Long.toString(count.getA()));
            writer.write(ApplicationProperties.KEY_VALUE_SEPARATOR);
            writer.write(Long.toString(count.getB()));

            if(i < length - 1) writer.write(ApplicationProperties.ARRAY_SEPARATOR);
        }
    }

    ///
}
