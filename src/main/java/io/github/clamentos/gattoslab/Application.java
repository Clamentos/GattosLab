package io.github.clamentos.gattoslab;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.lifecycle.ShutdownHook;
import io.github.clamentos.gattoslab.observability.ObservabilityService;
import io.github.clamentos.gattoslab.observability.database.ObservabilityDatabase;
import io.github.clamentos.gattoslab.observability.database.ObservabilityDirectory;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.LoggerRoot;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
import io.github.clamentos.gattoslab.observability.metrics.RequestMetricsService;
import io.github.clamentos.gattoslab.observability.metrics.SystemMetricsService;
import io.github.clamentos.gattoslab.observability.metrics.entities.RequestMetricsEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.SystemMetricsEntity;
import io.github.clamentos.gattoslab.scheduling.BatchScheduler;
import io.github.clamentos.gattoslab.security.SessionService;
import io.github.clamentos.gattoslab.server.ServerContainer;
import io.github.clamentos.gattoslab.server.components.connection.ConnectionsTracker;
import io.github.clamentos.gattoslab.server.http.handling.Filter;
import io.github.clamentos.gattoslab.server.http.handling.Handler;
import io.github.clamentos.gattoslab.server.http.handling.ResourceMappings;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.security.GeneralSecurityException;

///
public class Application {

    ///
    private static final Logger logger = new Logger();

    ///..
    private static ResourceMappings resourceMappingsForTests;
    private static ShutdownHook shutdownHookForTests;

    ///
    public static void main() {

        try {

            start();
        }

        catch(final GeneralSecurityException | IOException | RuntimeException exc) {

            logger.error("Could not start", exc);
        }
    }

    ///
    public static void start() throws GeneralSecurityException, IOException {

        final String pid = Long.toString(ProcessHandle.current().pid());
        logger.info("Starting Gatto's Lab with pid '" + pid + "'");

        final ShutdownHook shutdownHook = new ShutdownHook();

        shutdownHook.add(LoggerRoot.getInstance());
        Runtime.getRuntime().addShutdownHook(GenericUtils.createVirtualThread("gattos-lab-shutdown-hook-task", shutdownHook));

        final ApplicationProperties applicationProperties = LoggerRoot.getInstance().getApplicationProperties();

        logger.info("Using profile '" + System.getenv("PROFILE_PATH") + "'");
        logger.info("Illegal user path contains: " + applicationProperties.getIllegalPathContains());

        final BatchScheduler batchScheduler = new BatchScheduler();
        shutdownHook.add(batchScheduler);

        final Logger fileLogger = new Logger(ObservabilityDirectory.class.getSimpleName());

        final ObservabilityDirectory<RequestMetricsEntity> requestObservabilityDirectory = new ObservabilityDirectory<>(

            fileLogger,
            applicationProperties.getRequestMetricsFilePathTemplate()
        );

        final ObservabilityDirectory<SystemMetricsEntity> systemObservabilityDirectory = new ObservabilityDirectory<>(

            fileLogger,
            applicationProperties.getSystemMetricsFilePathTemplate()
        );

        final SquashingLogger squashingLogger = new SquashingLogger(applicationProperties, batchScheduler);
        shutdownHook.add(squashingLogger);

        final RequestMetricsService requestMetricsService = new RequestMetricsService(

            applicationProperties,
            batchScheduler,
            squashingLogger,
            requestObservabilityDirectory
        );

        shutdownHook.add(requestMetricsService);

        final ConnectionsTracker connectionsTracker = new ConnectionsTracker(applicationProperties, squashingLogger);
        shutdownHook.add(connectionsTracker);

        final SystemMetricsService systemMetricsService = new SystemMetricsService(

            applicationProperties,
            batchScheduler,
            connectionsTracker,
            systemObservabilityDirectory
        );

        shutdownHook.add(systemMetricsService);

        final ObservabilityDatabase observabilityDatabase = new ObservabilityDatabase(

            LoggerRoot.getInstance().getLogsDirectory(),
            requestObservabilityDirectory,
            systemObservabilityDirectory
        );

        final ObservabilityService observabilityService = new ObservabilityService(

            applicationProperties,
            batchScheduler,
            requestMetricsService,
            systemMetricsService,
            observabilityDatabase
        );

        final ResourceMappings resourceMappings = new ResourceMappings(applicationProperties);
        final SessionService sessionService = new SessionService(applicationProperties, batchScheduler, squashingLogger);
        final Handler handler = new Handler(observabilityService, sessionService, connectionsTracker);

        final Filter filter = new Filter(

            applicationProperties,
            observabilityService,
            squashingLogger,
            resourceMappings,
            sessionService,
            batchScheduler
        );

        final ServerContainer requestExchanger = new ServerContainer(

            applicationProperties,
            batchScheduler,
            connectionsTracker,
            observabilityService,
            filter,
            handler
        );

        shutdownHook.add(requestExchanger);

        resourceMappingsForTests = resourceMappings;
        shutdownHookForTests = shutdownHook;
    }

    ///.
    public static ResourceMappings exposeResourceMappingsForTests() {

        return resourceMappingsForTests;
    }

    ///..
    public static ShutdownHook exposeShutdownHookForTests() {

        return shutdownHookForTests;
    }

    ///
}
