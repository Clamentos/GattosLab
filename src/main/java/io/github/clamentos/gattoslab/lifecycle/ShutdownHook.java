package io.github.clamentos.gattoslab.lifecycle;

///
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.LoggerRoot;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
import io.github.clamentos.gattoslab.observability.metrics.RequestMetricsService;
import io.github.clamentos.gattoslab.observability.metrics.SystemMetricsService;
import io.github.clamentos.gattoslab.scheduling.BatchScheduler;
import io.github.clamentos.gattoslab.server.ServerContainer;
import io.github.clamentos.gattoslab.server.components.connection.ConnectionsTracker;

///..
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

///
public class ShutdownHook implements Runnable {

    ///
    private final Logger logger;

    ///..
    private final Map<Integer, List<Closeable>> closeables;
    private final Map<Class<? extends Closeable>, Integer> priorities;

    ///
    public ShutdownHook() {

        this.logger = new Logger();

        this.closeables = new TreeMap<>();
        this.priorities = HashMap.newHashMap(7);

        this.priorities.put(BatchScheduler.class, 0);
        this.priorities.put(ServerContainer.class, 1);
        this.priorities.put(SystemMetricsService.class, 2);
        this.priorities.put(RequestMetricsService.class, 3);
        this.priorities.put(ConnectionsTracker.class, 4);
        this.priorities.put(SquashingLogger.class, 5);
        this.priorities.put(LoggerRoot.class, 6);
    }

    ///
    public void add(final Closeable closeable) {

        this.closeables.computeIfAbsent(this.priorities.get(closeable.getClass()), _ -> new ArrayList<>()).add(closeable);
    }

    ///..
    @Override
    public void run() {

        this.logger.info("Begin shutdown...");

        for(final List<Closeable> closeableList : this.closeables.values()) {

            final int length = closeableList.size();

            for(int i = 0; i < length; i++) {

                final Closeable closeable = closeableList.get(i);

                this.close(closeable);
                if(closeable instanceof LoggerRoot) this.logger.info("End shutdown");
            }
        }
    }

    ///.
    private void close(final Closeable closeable) {

        final String closeableClassName = closeable.getClass().getSimpleName();

        try {

            closeable.close();
            this.logger.info("Closed '" + closeableClassName + "'");
        }

        catch(final IOException | RuntimeException exc) {

            this.logger.error("Could not close '" + closeableClassName + "'", exc);
        }
    }

    ///
}
