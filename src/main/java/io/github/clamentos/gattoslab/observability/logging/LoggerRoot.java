package io.github.clamentos.gattoslab.observability.logging;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.OneTimeCloseable;
import io.github.clamentos.gattoslab.datastructures.Siphon;
import io.github.clamentos.gattoslab.observability.database.ObservabilityDirectory;
import io.github.clamentos.gattoslab.observability.logging.entities.LogEvent;
import io.github.clamentos.gattoslab.observability.logging.entities.components.LogSeverity;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

///..
import lombok.Getter;

///
public final class LoggerRoot extends OneTimeCloseable {

    ///
    public static final StringWriter EXCEPTION_STRING_WRITER = new StringWriter();
    public static final PrintWriter EXCEPTION_PRINT_WRITER = new PrintWriter(EXCEPTION_STRING_WRITER);

    ///..
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final int SLEEP_NANOS = 100_000;

    ///..
    private static LoggerRoot INSTANCE;

    ///..
    static {

        try {

            INSTANCE = new LoggerRoot();
        }

        catch(final IOException | RuntimeException exc) {

            logStderr("Could not initialize " + LoggerRoot.class.getSimpleName(), exc);
            System.exit(1);
        }
    }

    ///.
    @Getter
    private final ApplicationProperties applicationProperties;

    @Getter
    private final ObservabilityDirectory<LogEvent> logsDirectory;

    ///..
    private final Siphon<LogEvent> primarySiphon;
    private final Siphon<LogEvent> secondarySiphon;
    private final AtomicReference<Siphon<LogEvent>> currentSiphonReference;
    private final AtomicLong logIdCounter;

    ///..
    private final Thread drainWorker;

    ///
    private LoggerRoot() throws IOException, IllegalArgumentException {

        this.applicationProperties = new ApplicationProperties(false);
        this.logsDirectory = new ObservabilityDirectory<>(null, this.applicationProperties.getLogsFilePathTemplate());

        this.primarySiphon = new Siphon<>(LogEvent.class, ApplicationProperties.LOG_SIPHON_CAPACITY, LogEvent::new, this::drainSiphonTask);
        this.secondarySiphon = new Siphon<>(LogEvent.class, ApplicationProperties.LOG_SIPHON_CAPACITY, LogEvent::new, this::drainSiphonTask);
        this.currentSiphonReference = new AtomicReference<>(this.primarySiphon);
        this.logIdCounter = new AtomicLong();

        this.drainWorker = GenericUtils.spawnVirtualThread("gattos-lab-log-siphon-drain-task", this::forceDrainSiphonTask);
    }

    ///
    public static LoggerRoot getInstance() {

        return INSTANCE;
    }

    ///..
    public static void logStderr(final String message, final Throwable exception) {

        System.err.print(DATE_FORMATTER.format(LocalDateTime.now(GenericUtils.DEFAULT_ZONE_ID)) + ": " + message + " ");
        if(exception != null) exception.printStackTrace(System.err);
        System.err.print("\n");
    }

    ///
    public void info(final String logger, final String message) {

        this.log(LogSeverity.INFO, logger, message, null);
    }

    ///..
    public void warning(final String logger, final String message, final Throwable exception) {

        this.log(LogSeverity.WARNING, logger, message, exception);
    }

    ///..
    public void error(final String logger, final String message, final Throwable exception) {

        this.log(LogSeverity.ERROR, logger, message, exception);
    }

    ///.
    @Override
    protected void doClose() throws IOException {

        this.drainWorker.interrupt();

        try {

            if(!this.drainWorker.join(ApplicationProperties.LOGGER_SHUTDOWN_TIMEOUT)) {

                logStderr("Timed-out while joining '" + this.drainWorker.getName() + "'", null);
            }
        }

        catch(final InterruptedException _) {

            logStderr("Interrupted wile joining, force quitting", null);
            Thread.currentThread().interrupt();
        }

        EXCEPTION_STRING_WRITER.close();
        EXCEPTION_PRINT_WRITER.close();
    }

    ///.
    private void log(final LogSeverity severity, final String logger, final String message, final Throwable exception) {

        int attempts = ApplicationProperties.MAX_OBSERVABILITY_POLL_ATTEMPTS;

        while(attempts > 0 && !this.currentSiphonReference.get().update(entity -> this.updateLogEvent(entity, severity, logger, message, exception))) {

            GenericUtils.silentSleepNanos(SLEEP_NANOS);
            attempts--;
        }

        if(attempts == 0) logStderr(LoggerRoot.class.getSimpleName() + ".log(...) timed out", null);
    }

    ///..
    private void updateLogEvent(final LogEvent event, final LogSeverity severity, final String logger, final String message, final Throwable exception) {

        event.setId(this.logIdCounter.getAndIncrement());
        event.setTimestamp(System.currentTimeMillis());
        event.setSeverity(severity);
        event.setThread(Thread.currentThread().getName());
        event.setLogger(logger);
        event.setMessage(message);
        event.setException(exception);
    }

    ///..
    private void drainSiphonTask(final List<LogEvent> logEvents) {

        if(!logEvents.isEmpty()) {

            final Siphon<LogEvent> previousSiphon;

            if(this.currentSiphonReference.compareAndSet(this.primarySiphon, this.secondarySiphon)) {

                previousSiphon = this.primarySiphon;
            }

            else {

                this.currentSiphonReference.set(this.primarySiphon);
                previousSiphon = this.secondarySiphon;
            }

            while(previousSiphon.isUpdating()) {

                GenericUtils.silentSleepNanos(SLEEP_NANOS);
            }

            try {

                this.logsDirectory.write(logEvents);
                EXCEPTION_STRING_WRITER.getBuffer().trimToSize();
            }

            catch(final IOException exc) {

                this.error(LoggerRoot.class.getSimpleName() + ".drainSiphonTask(...)", "Could not write to file", exc);
            }
        }
    }

    ///..
    private void forceDrainSiphonTask() {

        final long sleepAmount = ApplicationProperties.LOG_SIPHON_DRAIN_TASK_POLL_PERIOD.toMillis();
        GenericUtils.silentSleep(sleepAmount - (System.currentTimeMillis() % sleepAmount));

        while(!Thread.currentThread().isInterrupted()) {

            this.currentSiphonReference.get().drain();
            GenericUtils.silentSleep(sleepAmount);
        }

        this.currentSiphonReference.get().drain();
    }

    ///
}
