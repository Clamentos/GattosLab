package io.github.clamentos.gattoslab.server;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.observability.ObservabilityService;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
import io.github.clamentos.gattoslab.scheduling.BatchScheduler;
import io.github.clamentos.gattoslab.server.components.connection.ConnectionsTracker;
import io.github.clamentos.gattoslab.server.http.HttpServer;
import io.github.clamentos.gattoslab.server.http.handling.Filter;
import io.github.clamentos.gattoslab.server.http.handling.Handler;
import io.github.clamentos.gattoslab.server.tunnel.TunnelServer;

///..
import java.io.Closeable;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

///..
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

///
public final class ServerContainer implements Closeable {

    ///
    private final Logger logger;
    private final SquashingLogger squashingLogger;

    ///..
    private final ApplicationProperties applicationProperties;
    private final ConnectionsTracker connectionsTracker;
    private final ObservabilityService observabilityService;
    private final Filter filter;
    private final Handler handler;

    ///..
    private final AtomicReference<HttpServer> httpServerReference;
    private final AtomicReference<TunnelServer> tunnelServerReference;
    private final AtomicLong keystoreTimestamp;

    ///..
    private final ReentrantLock lock;

    ///
    public ServerContainer(

        final ApplicationProperties applicationProperties,
        final SquashingLogger squashingLogger,
        final BatchScheduler batchScheduler,
        final ConnectionsTracker connectionsTracker,
        final ObservabilityService observabilityService,
        final Filter filter,
        final Handler handler

    ) throws GeneralSecurityException, IOException {

        this.logger = new Logger();
        this.squashingLogger = squashingLogger;

        this.applicationProperties = applicationProperties;
        this.connectionsTracker = connectionsTracker;
        this.observabilityService = observabilityService;
        this.filter = filter;
        this.handler = handler;

        this.httpServerReference = new AtomicReference<>();
        this.tunnelServerReference = new AtomicReference<>();
        this.keystoreTimestamp = new AtomicLong();

        this.lock = new ReentrantLock();

        try {

            this.keystoreTimestamp.set(Files.getLastModifiedTime(applicationProperties.getSslKeyStorePath()).toMillis());
        }

        catch(final IOException exc) {

            this.logger.error("Could not get keystore file last modified time", exc);
        }

        this.instantiateServers();
        batchScheduler.schedule(this::regenerateServerTask, "gattoslab-server-regeneration-task", applicationProperties.getServerRegenerationCron());
    }

    ///
    @Override
    public void close() throws IOException {

        this.logger.info("Begin shutdown...");
        this.lock.lock();

        this.httpServerReference.get().close();
        this.tunnelServerReference.get().close();

        this.lock.unlock();
        this.logger.info("End shutdown");
    }

    ///.
    private void regenerateServerTask(final long now) {

        this.lock.lock();

        try {

            final FileTime fileTime = Files.getLastModifiedTime(applicationProperties.getSslKeyStorePath());
            final long fileTimeMillis = fileTime.toMillis();

            if(fileTimeMillis > this.keystoreTimestamp.get()) {

                this.logger.info("Begin server regeneration...");

                this.close();
                this.connectionsTracker.reset();
                this.instantiateServers();
                this.keystoreTimestamp.set(fileTimeMillis);

                this.logger.info("End server regeneration");
            }
        }

        catch(final GeneralSecurityException | IOException | RuntimeException  exc) {

            this.logger.error("Could not regenerate server", exc);
        }

        lock.unlock();
    }

    ///..
    private void instantiateServers() throws GeneralSecurityException, IOException {

        final SSLContext sslContext = this.createSSLContext(

            applicationProperties.getSslKeyStorePath(),
            applicationProperties.getSslKeyStorePassword()
        );

        this.httpServerReference.set(new HttpServer(

            this.squashingLogger,
            this.connectionsTracker,
            this.applicationProperties,
            sslContext,
            this.observabilityService,
            this.filter,
            this.handler
        ));

        this.tunnelServerReference.set(new TunnelServer(

            this.squashingLogger,
            this.connectionsTracker,
            this.applicationProperties,
            sslContext
        ));
    }

    ///..
    private SSLContext createSSLContext(final Path certificate, final String keyStorePassword) throws GeneralSecurityException, IOException  {

        this.logger.info("Loading SSL certificate start...");

        final char[] rawKeyStorePassword = keyStorePassword.toCharArray();
        final KeyManagerFactory keyManagerFactory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());

        keyManagerFactory.init(this.loadKeyStore(certificate, rawKeyStorePassword), rawKeyStorePassword);

        final SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(keyManagerFactory.getKeyManagers(), null, null);

        this.logger.info("Loading SSL certificate end");
        return sslContext;
    }

    ///..
    private KeyStore loadKeyStore(final Path certificate, final char[] password) throws GeneralSecurityException, IOException {

        try(final InputStream keyStoreStream = new FileInputStream(certificate.toString())) {

            this.logger.info("Key store file grabbed " + (keyStoreStream != null));

            final KeyStore loadedKeyStore = KeyStore.getInstance("PKCS12");
            loadedKeyStore.load(keyStoreStream, password);

            return loadedKeyStore;
        }
    }

    ///
}
