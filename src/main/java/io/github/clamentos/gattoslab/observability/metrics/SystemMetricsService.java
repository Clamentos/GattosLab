package io.github.clamentos.gattoslab.observability.metrics;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.FastAtomicCounter;
import io.github.clamentos.gattoslab.datastructures.OneTimeCloseable;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.observability.database.ObservabilityDirectory;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.metrics.entities.SystemMetricsEntity;
import io.github.clamentos.gattoslab.scheduling.BatchScheduler;
import io.github.clamentos.gattoslab.server.components.connection.ConnectionsTracker;

///..
import java.io.IOException;
import java.lang.management.ClassLoadingMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.ThreadMXBean;
import java.nio.file.FileStore;
import java.nio.file.FileSystems;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

///..
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingStream;

///
public final class SystemMetricsService extends OneTimeCloseable {

    ///
    private final Logger logger;

    ///..
    private final ObservabilityDirectory<SystemMetricsEntity> systemMetricsDirectory;

    ///..
    private final ThreadMXBean threadMXBean;
    private final MemoryMXBean memoryMXBean;
    private final ClassLoadingMXBean classLoadingMXBean;
    private final RecordingStream recordingStream;
    private final ConnectionsTracker connectionsTracker;

    ///..
    private final AtomicLong fileReads;
    private final AtomicLong fileWrites;

    private final AtomicLong socketReads;
    private final AtomicLong socketWrites;

    private final AtomicLong gcCounts;
    private final AtomicLong gcPauseMilliseconds;

    private final AtomicLong cpuLoadJvmUser;
    private final AtomicLong cpuLoadJvmSystem;
    private final AtomicLong cpuLoadMachineTotal;

    private final AtomicLong systemMemoryUsed;

    private final AtomicLong requestMetricsEquilibrium;

    ///..
    private final AtomicLong sampleCounter;
    private final AtomicLong dumpCounter;

    ///
    public SystemMetricsService(

        final ApplicationProperties applicationProperties,
        final BatchScheduler batchScheduler,
        final ConnectionsTracker connectionsTracker,
        final ObservabilityDirectory<SystemMetricsEntity> systemMetricsDirectory
    ) {

        this.logger = new Logger();

        this.systemMetricsDirectory = systemMetricsDirectory;

        this.threadMXBean = ManagementFactory.getThreadMXBean();
        this.memoryMXBean = ManagementFactory.getMemoryMXBean();
        this.classLoadingMXBean = ManagementFactory.getClassLoadingMXBean();
        this.recordingStream = new RecordingStream();
        this.connectionsTracker = connectionsTracker;

        this.fileReads = new AtomicLong();
        this.fileWrites = new AtomicLong();

        this.socketReads = new AtomicLong();
        this.socketWrites = new AtomicLong();

        this.gcCounts = new AtomicLong();
        this.gcPauseMilliseconds = new AtomicLong();

        this.cpuLoadJvmUser = new AtomicLong();
        this.cpuLoadJvmSystem = new AtomicLong();
        this.cpuLoadMachineTotal = new AtomicLong();

        this.systemMemoryUsed = new AtomicLong();

        this.requestMetricsEquilibrium = new AtomicLong();

        this.sampleCounter = new AtomicLong();
        this.dumpCounter = new AtomicLong();

        this.enableRecording("jdk.FileRead", _ -> this.fileReads.incrementAndGet());
        this.enableRecording("jdk.FileWrite", _ -> this.fileWrites.incrementAndGet());
        this.enableRecording("jdk.SocketRead", _ -> this.socketReads.incrementAndGet());
        this.enableRecording("jdk.SocketWrite", _ -> this.socketWrites.incrementAndGet());

        this.enableRecording("jdk.GarbageCollection", event -> {

            this.gcCounts.incrementAndGet();
            this.gcPauseMilliseconds.addAndGet(event.getDuration().get(ChronoUnit.NANOS) / 1_000_000);
        });

        final long samplingPeriod = batchScheduler.schedule(

            this::sampleTask,
            "gattos-lab-system-metrics-poll-task",
            applicationProperties.getSystemMetricsPollCron()
        );

        this.enablePeriodicRecording("jdk.CPULoad", samplingPeriod, event -> {

            this.sampleCounter.incrementAndGet();

            this.cpuLoadJvmUser.set((long)(Math.ceil(event.getDouble("jvmUser") * 100)));
            this.cpuLoadJvmSystem.set((long)(Math.ceil(event.getDouble("jvmSystem") * 100)));
            this.cpuLoadMachineTotal.set((long)(Math.ceil(event.getDouble("machineTotal") * 100)));
        });

        this.enablePeriodicRecording("jdk.PhysicalMemory", samplingPeriod, event -> this.systemMemoryUsed.set(event.getLong("usedSize")));
        this.recordingStream.startAsync();
    }

    ///
    public void requestStarted() {

        this.requestMetricsEquilibrium.incrementAndGet();
    }

    ///..
    public void requestMetricCreated() {

        this.requestMetricsEquilibrium.decrementAndGet();
    }

    ///.
    @Override
    protected void doClose() {

        this.logger.info("Begin shutdown...");
        this.recordingStream.close();
        this.logger.info("End shutdown");
    }

    ///.
    private void enableRecording(final String name, final Consumer<RecordedEvent> action) {

        this.recordingStream.enable(name).withoutStackTrace();
        this.recordingStream.onEvent(name, action);
    }

    ///..
    private void enablePeriodicRecording(final String name, final long samplingPeriod, final Consumer<RecordedEvent> action) {

        this.recordingStream.enable(name).withoutStackTrace().withPeriod(Duration.ofMillis(samplingPeriod));
        this.recordingStream.onEvent(name, action);
    }

    ///..
    private List<Pair<String, Long>> getStorageUsed() {

        final List<Pair<String, Long>> storageUsed = new ArrayList<>();

        for(final FileStore fileStore : FileSystems.getDefault().getFileStores()) {

            final String name = fileStore.toString();

            try {

                final long usedSpace = fileStore.getTotalSpace() - fileStore.getUnallocatedSpace();
                if(usedSpace > 0) storageUsed.add(new Pair<>(name, usedSpace));
            }

            catch(final IOException exc) {

                this.logger.error("Could not get filesystem usage for '" + name + "'", exc);
            }
        }

        return storageUsed;
    }

    ///..
    private List<Pair<String, Long>> populateEventCounters(final Map<Pair<String, Integer>, FastAtomicCounter> eventCounters) {

        final List<Pair<String, Long>> result = new ArrayList<>(eventCounters.size());

        for(final Entry<Pair<String, Integer>, FastAtomicCounter> entry : eventCounters.entrySet()) {

            final Pair<String, Integer> address = entry.getKey();
            result.add(new Pair<>(address.getA() + ':' + address.getB(), entry.getValue().get()));
        }

        return result;
    }

    ///..
    private void sampleTask(final long now) {

        final long sampleCounterValue = this.sampleCounter.get();

        if(this.dumpCounter.get() >= sampleCounterValue) return;
        this.dumpCounter.set(sampleCounterValue);

        final List<SystemMetricsEntity> systemMetric = List.of(new SystemMetricsEntity(

            now,
            this.threadMXBean.getThreadCount(),
            this.classLoadingMXBean.getLoadedClassCount(),
            this.connectionsTracker.getConnectionCount(),
            this.connectionsTracker.getConnectedIpCount(),
            this.fileReads.getAndSet(0),
            this.fileWrites.getAndSet(0),
            this.socketReads.getAndSet(0),
            this.socketWrites.getAndSet(0),
            this.gcCounts.getAndSet(0),
            this.gcPauseMilliseconds.getAndSet(0),
            this.cpuLoadJvmUser.getAndSet(0),
            this.cpuLoadJvmSystem.getAndSet(0),
            this.cpuLoadMachineTotal.getAndSet(0),
            this.systemMemoryUsed.getAndSet(0),
            this.memoryMXBean.getNonHeapMemoryUsage().getUsed(),
            this.memoryMXBean.getHeapMemoryUsage().getUsed(),
            this.requestMetricsEquilibrium.get(),
            this.getStorageUsed(),
            this.populateEventCounters(this.connectionsTracker.getConnectionOpenedEventCounters()),
            this.populateEventCounters(this.connectionsTracker.getConnectionClosedEventCounters())
        ));

        try {

            this.systemMetricsDirectory.write(systemMetric);
        }

        catch(final IOException exc) {

            this.logger.error("Could not write to system metrics file", exc);
        }
    }

    ///
}
