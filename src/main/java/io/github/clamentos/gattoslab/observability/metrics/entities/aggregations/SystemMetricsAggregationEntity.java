package io.github.clamentos.gattoslab.observability.metrics.entities.aggregations;

///
import io.github.clamentos.gattoslab.datastructures.MutableLong;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.observability.metrics.entities.SystemMetricsEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.chart.LineChartEntry;

///..
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

///..
import lombok.Getter;

///
@Getter

///
public final class SystemMetricsAggregationEntity {

    ///
    private static final String[] probeNames = {

        "Platform threads",
        "Classes loaded",
        "Connected IPs",
        "File reads",
        "File writes",
        "Socket reads",
        "Socket writes",
        "GC counts",
        "GC pauses (ms)",
        "CPU load JVM user",
        "CPU load JVM system",
        "CPU load machine total",
        "System memory used",
        "Meta space used",
        "Heap used",
        "Equilibrium",
        "Sockets active"
    };

    ///..
    private static final String[] dynamicProbeNames = {

        "Storage used",
        "Sockets opened",
        "Sockets closed"
    };

    ///..
    private static final String[] chartKeys = {

        "threads",
        "classes",
        "connectedIps",
        "ioUtilization",
        "garbageCollector",
        "cpuUtilization",
        "memoryUtilization",
        "requestMetricsEquilibrium",
        "storageUtilization",
        "sockets"
    };

    ///.
    private long platformThreads;                           // spot               (+-)  -> avg [count]
    private long classesLoaded;                             // spot               (+-)  -> avg [count]
    private long sockets;                                   // spot               (+-)  -> avg [count]
    private long connectedIps;                              // spot               (+-)  -> avg [count]
    private long fileReads;                                 // accumulate & reset (+-)  -> sum [count]
    private long fileWrites;                                // accumulate & reset (+-)  -> sum [count]
    private long socketReads;                               // accumulate & reset (+-)  -> sum [count]
    private long socketWrites;                              // accumulate & reset (+-)  -> sum [count]
    private long gcCounts;                                  // accumulate & reset (+-)  -> sum [count]
    private long gcPauseMilliseconds;                       // accumulate & reset (+-)  -> sum [duration]
    private long cpuLoadJvmUser;                            // accumulate & reset (+-)  -> avg [%]
    private long cpuLoadJvmSystem;                          // accumulate & reset (+-)  -> avg [%]
    private long cpuLoadMachineTotal;                       // accumulate & reset (+-)  -> avg [%]
    private long systemMemoryUsed;                          // accumulate & reset (+-)  -> avg [bytes]
    private long metaSpaceUsed;                             // spot               (+-)  -> avg [bytes]
    private long heapUsed;                                  // spot               (+-)  -> avg [bytes]
    private long requestMetricsEquilibrium;                 // spot               (+-)  -> sum [pressure]

    private final Map<String, MutableLong> storageUsed;    // spot               (+-)  -> avg [bytes]
    private final Map<String, MutableLong> socketsOpened;  // spot               (+-)  -> avg [count]
    private final Map<String, MutableLong> socketsClosed;  // spot               (+-)  -> avg [count]

    ///..
    private long count;

    ///
    public SystemMetricsAggregationEntity() {

        this.storageUsed = new HashMap<>();
        this.socketsOpened = new HashMap<>();
        this.socketsClosed = new HashMap<>();
    }

    ///
    public static String[] getProbeNames() {

        return probeNames;
    }

    ///..
    public static String[] getDynamicProbeNames() {

        return dynamicProbeNames;
    }

    ///..
    public static String[] getChartKeys() {

        return chartKeys;
    }

    ///
    public void update(final SystemMetricsEntity systemMetric, final List<Set<String>> maxDynamics) {

        this.platformThreads += systemMetric.getPlatformThreads();
        this.classesLoaded += systemMetric.getClassesLoaded();
        this.sockets += systemMetric.getSockets();
        this.connectedIps += systemMetric.getConnectedIps();
        this.fileReads += systemMetric.getFileReads();
        this.fileWrites += systemMetric.getFileWrites();
        this.socketReads += systemMetric.getSocketReads();
        this.socketWrites += systemMetric.getSocketWrites();
        this.gcCounts += systemMetric.getGcCounts();
        this.gcPauseMilliseconds += systemMetric.getGcPauseMilliseconds();
        this.cpuLoadJvmUser += systemMetric.getCpuLoadJvmUser();
        this.cpuLoadJvmSystem += systemMetric.getCpuLoadJvmSystem();
        this.cpuLoadMachineTotal += systemMetric.getCpuLoadMachineTotal();
        this.systemMemoryUsed += systemMetric.getSystemMemoryUsed();
        this.metaSpaceUsed += systemMetric.getMetaSpaceUsed();
        this.heapUsed += systemMetric.getHeapUsed();
        this.requestMetricsEquilibrium += systemMetric.getRequestMetricsEquilibrium();

        final List<Pair<String, Long>> storageUsedMetrics = systemMetric.getStorageUsed();
        final List<Pair<String, Long>> socketsOpenedMetrics = systemMetric.getSocketsOpened();
        final List<Pair<String, Long>> socketsClosedMetrics = systemMetric.getSocketsClosed();

        this.populate(storageUsedMetrics, this.storageUsed);
        this.populate(socketsOpenedMetrics, this.socketsOpened);
        this.populate(socketsClosedMetrics, this.socketsClosed);

        this.count++;

        if(storageUsedMetrics.size() > maxDynamics.get(0).size()) maxDynamics.set(0, this.storageUsed.keySet());
        if(socketsOpenedMetrics.size() > maxDynamics.get(1).size()) maxDynamics.set(1, this.socketsOpened.keySet());
        if(socketsClosedMetrics.size() > maxDynamics.get(2).size()) maxDynamics.set(2, this.socketsClosed.keySet());
    }

    ///..
    public void updateDatasets(final List<LineChartEntry> datasets, final int dataIndex, final List<Set<String>> maxDynamics) {

        datasets.get(0).getData()[dataIndex] = Math.ceilDiv(this.platformThreads, this.count);
        datasets.get(1).getData()[dataIndex] = Math.ceilDiv(this.classesLoaded, this.count);
        datasets.get(2).getData()[dataIndex] = Math.ceilDiv(this.connectedIps, this.count);
        datasets.get(3).getData()[dataIndex] = this.fileReads;
        datasets.get(4).getData()[dataIndex] = this.fileWrites;
        datasets.get(5).getData()[dataIndex] = this.socketReads;
        datasets.get(6).getData()[dataIndex] = this.socketWrites;
        datasets.get(7).getData()[dataIndex] = this.gcCounts;
        datasets.get(8).getData()[dataIndex] = this.gcPauseMilliseconds;
        datasets.get(9).getData()[dataIndex] = Math.ceilDiv(this.cpuLoadJvmUser, this.count);
        datasets.get(10).getData()[dataIndex] = Math.ceilDiv(this.cpuLoadJvmSystem, this.count);
        datasets.get(11).getData()[dataIndex] = Math.ceilDiv(this.cpuLoadMachineTotal, this.count);
        datasets.get(12).getData()[dataIndex] = Math.ceilDiv(this.systemMemoryUsed, this.count);
        datasets.get(13).getData()[dataIndex] = Math.ceilDiv(this.metaSpaceUsed, this.count);
        datasets.get(14).getData()[dataIndex] = Math.ceilDiv(this.heapUsed, this.count);
        datasets.get(15).getData()[dataIndex] = this.requestMetricsEquilibrium;
        datasets.get(16).getData()[dataIndex] = Math.ceilDiv(this.sockets, this.count);

        int datasetIndex = probeNames.length;

        datasetIndex = this.populateDataset(this.storageUsed, datasets, datasetIndex, dataIndex, maxDynamics.get(0));
        datasetIndex = this.populateDataset(this.socketsOpened, datasets, datasetIndex, dataIndex, maxDynamics.get(1));
        this.populateDataset(this.socketsClosed, datasets, datasetIndex, dataIndex, maxDynamics.get(2));
    }

    ///.
    private void populate(final List<Pair<String, Long>> metrics, final Map<String, MutableLong> target) {

        final int length = metrics.size();

        for(int i = 0; i < length; i++) {

            final Pair<String, Long> metric = metrics.get(i);
            final MutableLong value = target.computeIfAbsent(metric.getA(), _ -> new MutableLong(0));

            value.value = Math.max(value.value, metric.getB());
        }
    }

    ///..
    private int populateDataset(

        final Map<String, MutableLong> metrics,
        final List<LineChartEntry> datasets,
        final int datasetIndex,
        final int dataIndex,
        final Set<String> keys
    ) {

        int idx = datasetIndex;

        for(final String key : keys) {

            MutableLong amount = metrics.get(key);
            if(amount == null) amount = new MutableLong(0);

            datasets.get(idx++).getData()[dataIndex] = Math.ceilDiv(amount.value, this.count);
        }

        return idx;
    }

    ///
}
