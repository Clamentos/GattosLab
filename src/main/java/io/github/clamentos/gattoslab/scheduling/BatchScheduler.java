package io.github.clamentos.gattoslab.scheduling;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.MutableLong;
import io.github.clamentos.gattoslab.datastructures.OneTimeCloseable;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.scheduling.components.SimpleCron;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

///
public final class BatchScheduler extends OneTimeCloseable {

    ///
    private final Logger logger;
    private final Logger cronLogger;

    ///..
    private final List<SimpleCron> jobs;
    private final Map<Long, Thread> workers;

    ///..
    private final Thread scheduler;

    ///
    public BatchScheduler() {

        this.logger = new Logger();
        this.cronLogger = new Logger(SimpleCron.class.getSimpleName());

        this.jobs = new ArrayList<>();
        this.workers = new ConcurrentHashMap<>();

        this.scheduler = GenericUtils.spawnVirtualThread("gattos-lab-batch-scheduler-task", this::triggerJobsTask);
    }

    ///
    public long schedule(final Consumer<Long> task, final String name, final String simpleCron) {

        final SimpleCron cron = new SimpleCron(this.cronLogger, simpleCron, task, name);
        final long period = cron.getPeriod();

        this.jobs.add(cron);
        this.logger.info("Scheduled task '" + name + "', period: " + period + "ms");

        return period;
    }

    ///.
    @Override
    protected void doClose() {

        this.logger.info("Begin shutdown...");

        final Duration max = ApplicationProperties.MAX_SCHEDULER_SHUTDOWN_TIMEOUT;
        Duration timeout = ApplicationProperties.SCHEDULER_SHUTDOWN_TIMEOUT.multipliedBy(Math.max(this.workers.size(), 1));

        try {

            if(!this.scheduler.join(timeout.compareTo(max) > 0 ? max : timeout)) {

                this.logger.warning("Timed-out while joining '" + this.scheduler.getName() + "'");
            }

            this.joinJobs();
        }

        catch(final InterruptedException _) {

            this.logger.error("Interrupted wile joining '" + this.scheduler.getName() + "', force quitting");
            Thread.currentThread().interrupt();
        }

        this.logger.info("End shutdown");
    }

    ///.
    private void joinJobs() {

        this.logger.info("Exiting, joining " + this.workers.size() + " workers");

        for(final Thread worker : this.workers.values()) {

            final String name = worker.getName();
            this.logger.info("Joining '" + name + "'");

            try {

                if(!worker.join(ApplicationProperties.SCHEDULER_SHUTDOWN_TIMEOUT)) {

                    this.logger.warning("Timed-out while joining '" + name + "'");
                }
            }

            catch(final InterruptedException _) {

                this.logger.error("Interrupted wile joining, force quitting");
                Thread.currentThread().interrupt();

                return;
            }
        }
    }

    ///..
    private void triggerJobsTask() {

        final long pollPeriodMillis = ApplicationProperties.SCHEDULER_POLL_PERIOD.toMillis();
        final MutableLong idReference = new MutableLong(0);

        while(!super.isClosed()) {

            final long now = System.currentTimeMillis();
            final int length = this.jobs.size();

            for(int i = 0; i < length; i++) {

                this.jobs.get(i).trigger(now, idReference, this.workers);
            }

            GenericUtils.silentSleep(pollPeriodMillis);
        }
    }

    ///
}
