package io.github.clamentos.gattoslab;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.lifecycle.ShutdownHook;
import io.github.clamentos.gattoslab.observability.ObservabilityService;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.LoggerRoot;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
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

        logger.info("Using profile '" + System.getenv("profilePath") + "'");
        logger.info("Illegal user path contains: " + applicationProperties.getIllegalPathContains());

        final BatchScheduler batchScheduler = new BatchScheduler();
        shutdownHook.add(batchScheduler);

        final SquashingLogger squashingLogger = new SquashingLogger(batchScheduler, applicationProperties);
        shutdownHook.add(squashingLogger);

        final ConnectionsTracker connectionsTracker = new ConnectionsTracker(squashingLogger, applicationProperties);
        shutdownHook.add(connectionsTracker);

        final ObservabilityService observabilityService = new ObservabilityService(

            applicationProperties,
            squashingLogger,
            connectionsTracker,
            batchScheduler
        );

        shutdownHook.add(observabilityService);

        final ResourceMappings resourceMappings = new ResourceMappings(applicationProperties);
        final SessionService sessionService = new SessionService(squashingLogger, applicationProperties, batchScheduler);
        final Handler handler = new Handler(observabilityService, sessionService, connectionsTracker);

        final Filter filter = new Filter(

            observabilityService,
            applicationProperties,
            squashingLogger,
            resourceMappings,
            sessionService,
            batchScheduler
        );

        final ServerContainer requestExchanger = new ServerContainer(

            applicationProperties,
            squashingLogger,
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
