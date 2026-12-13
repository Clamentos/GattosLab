package io.github.clamentos.gattoslab.observability.metrics.entities.aggregations;

///
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

///..
import lombok.Getter;
import lombok.Setter;

///
@Getter
@Setter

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
        "Storage used",
        "Equilibrium",
        "Sockets active"
    };

    ///..
    private static final String[] chartKeys = {

        "threads",
        "classes",
        "ioResources",
        "ioUtilization",
        "connectedIps",
        "garbageCollector",
        "cpuUtilization",
        "memoryUtilization",
        "storageUtilization",
        "requestMetricsEquilibrium"
    };

    ///.
    private long platformThreads;               // spot               (+-)  -> avg [count]
    private long classesLoaded;                 // spot               (+-)  -> avg [count]
    private long sockets;                       // spot               (+-)  -> avg [count]
    private long connectedIps;                  // spot               (+-)  -> avg [count]
    private long fileReads;                     // accumulate & reset (+-)  -> sum [count]
    private long fileWrites;                    // accumulate & reset (+-)  -> sum [count]
    private long socketReads;                   // accumulate & reset (+-)  -> sum [count]
    private long socketWrites;                  // accumulate & reset (+-)  -> sum [count]
    private long gcCounts;                      // accumulate & reset (+-)  -> sum [count]
    private long gcPauseMilliseconds;           // accumulate & reset (+-)  -> sum [duration]
    private long cpuLoadJvmUser;                // accumulate & reset (+-)  -> avg [%]
    private long cpuLoadJvmSystem;              // accumulate & reset (+-)  -> avg [%]
    private long cpuLoadMachineTotal;           // accumulate & reset (+-)  -> avg [%]
    private long systemMemoryUsed;              // accumulate & reset (+-)  -> avg [bytes]
    private long metaSpaceUsed;                 // spot               (+-)  -> avg [bytes]
    private long heapUsed;                      // spot               (+-)  -> avg [bytes]
    private long storageUsed;                   // spot               (+-)  -> avg [bytes]
    private long requestMetricsEquilibrium;     // spot               (+-)  -> sum [pressure]

    private Map<String, AtomicLong> socketsOpened;
    private Map<String, AtomicLong> socketsClosed;

    ///..
    private long count;

    ///.
    public static String[] getProbeNames() {

        return probeNames;
    }

    ///..
    public static String[] getChartKeys() {

        return chartKeys;
    }

    ///
}
