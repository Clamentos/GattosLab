package io.github.clamentos.gattoslab.security;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
import io.github.clamentos.gattoslab.scheduling.BatchScheduler;
import io.github.clamentos.gattoslab.security.components.SecurityFailure;
import io.github.clamentos.gattoslab.security.components.Session;
import io.github.clamentos.gattoslab.server.http.exchange.components.ChunkedResponseBodyCallback;
import io.github.clamentos.gattoslab.server.http.exchange.components.HttpExchange;
import io.github.clamentos.gattoslab.server.http.exchange.components.HttpHeader;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

///
public final class SessionService {

    ///
    private final Logger logger;
    private final SquashingLogger squashingLogger;

    ///..
    private final Map<MutableString, Session> sessions;
    private final AtomicInteger sessionCounter;

    ///..
    private final Random randomness;
    private final MessageDigest digester;

    ///..
    private final byte[] loginPasswordHash;
    private final String cookieProperties;
    private final Map<SecurityFailure, Pair<SecurityFailure, Long>> failuresCache;

    ///..
    public SessionService(

        final SquashingLogger squashingLogger,
        final ApplicationProperties applicationProperties,
        final BatchScheduler batchScheduler

    ) throws NoSuchAlgorithmException {

        this.logger = new Logger();
        this.squashingLogger = squashingLogger;

        this.sessions = new ConcurrentHashMap<>();
        this.sessionCounter = new AtomicInteger();

        this.randomness = SecureRandom.getInstanceStrong();
        this.digester = MessageDigest.getInstance("SHA3-512");

        final HexFormat hexer = HexFormat.of();

        this.loginPasswordHash = hexer.parseHex(new String(applicationProperties.getLoginPasswordHash().getBytes(StandardCharsets.ISO_8859_1)));
        this.cookieProperties = applicationProperties.getCookieProperties();

        this.failuresCache = new EnumMap<>(SecurityFailure.class);
        this.failuresCache.put(SecurityFailure.INCORRECT_PASSWORD, new Pair<>(SecurityFailure.INCORRECT_PASSWORD, null));
        this.failuresCache.put(SecurityFailure.TOO_MANY_SESSIONS, new Pair<>(SecurityFailure.TOO_MANY_SESSIONS, null));

        batchScheduler.schedule(

            this::removeExpiredTask,
            "gattos-lab-session-maintenance-task",
            ApplicationProperties.SESSION_SERVICE_MAINTENANCE_CRON
        );
    }

    ///
    public Pair<SecurityFailure, Long> login(final HttpExchange exchange) {

        final String authorizationHeader = exchange.getRequestHeaders().get(HttpHeader.AUTHORIZATION);

        if(authorizationHeader == null || !this.isPasswordCorrect(authorizationHeader)) {

            this.squashingLogger.warning(GenericUtils.composeMessageForSquash("Login failed for", exchange));
            GenericUtils.silentSleep(ApplicationProperties.LOGIN_FAILURE_PAUSE_DURATION.toMillis());

            return this.failuresCache.get(SecurityFailure.INCORRECT_PASSWORD);
        }

        final int currentSessionCount = this.sessionCounter.getAndUpdate((currentValue -> Math.min(

            currentValue + 1,
            ApplicationProperties.MAX_SESSIONS
        )));

        if(currentSessionCount >= ApplicationProperties.MAX_SESSIONS) {

            this.squashingLogger.warning(GenericUtils.composeMessageForSquash("Too many sessions tripped"));
            return this.failuresCache.get(SecurityFailure.TOO_MANY_SESSIONS);
        }

        final long sessionDuration = ApplicationProperties.SESSION_DURATION.toMillis();
        final long sessionExpiration = System.currentTimeMillis() + sessionDuration;
        final byte[] sessionId = new byte[ApplicationProperties.SESSION_ID_SIZE];

        this.randomness.nextBytes(sessionId);

        final Session session = new Session(

            new MutableString(Base64.getEncoder().encode(sessionId)),
            GenericUtils.composeFingerprint(exchange),
            sessionExpiration
        );

        exchange.getResponseHeaders().put(

            HttpHeader.SET_COOKIE,
            (ApplicationProperties.SESSION_COOKIE_NAME + session.getSessionId() + this.cookieProperties + (sessionDuration / 1000))
        );

        this.sessions.put(session.getSessionId(), session);
        this.logger.info("Login successfull for " + GenericUtils.composeFingerprint(exchange));

        return new Pair<>(null, sessionExpiration);
    }

    ///..
    public SecurityFailure isAllowed(final HttpExchange exchange) {

        final MutableString sessionId = this.extractSessionIdCookie(exchange.getRequestHeaders().get(HttpHeader.COOKIE));
        if(sessionId == null) return SecurityFailure.NO_COOKIE_FOUND;

        final Session session = this.sessions.get(sessionId);

        if(session == null) return SecurityFailure.NO_SESSION_FOUND;
        if(session.getExpiresAt() < exchange.getStartTime()) return SecurityFailure.EXPIRED_SESSION;

        return null;
    }

    ///..
    public void logout(final HttpExchange exchange) {

        final MutableString sessionId = this.extractSessionIdCookie(exchange.getRequestHeaders().get(HttpHeader.COOKIE));
        if(sessionId == null) return;

        if(this.sessions.remove(sessionId) != null) {

            this.logger.info("Logout successfull for " + GenericUtils.composeFingerprint(exchange));
            this.sessionCounter.decrementAndGet();
        }
    }

    ///..
    public ChunkedResponseBodyCallback getSessions() {

        return writer -> {

            for(final Session session : this.sessions.values()) {

                System.out.println("DBG session " + session.getFingerprint());
                session.stream(writer);
                writer.write('\n');
            }
        };
    }

    ///.
    private boolean isPasswordCorrect(final String password) {

        final byte[] hash = this.digester.digest(password.getBytes(StandardCharsets.ISO_8859_1));
        return MessageDigest.isEqual(hash, this.loginPasswordHash);
    }

    ///..
    private MutableString extractSessionIdCookie(final String cookies) {

        if(cookies == null || cookies.isEmpty()) return null;

        final int index = cookies.indexOf(ApplicationProperties.SESSION_COOKIE_NAME);
        if(index == -1) return null;

        final int length = cookies.length();
        final MutableString buffer = new MutableString(80);

        for(int i = index + ApplicationProperties.SESSION_COOKIE_NAME.length(); i < length; i++) {

            final char currentChar = cookies.charAt(i);

            if(currentChar == ';') break;
            else buffer.append(currentChar);
        }

        return buffer;
    }

    ///..
    private void removeExpiredTask(final long now) {

        int removedCounter = 0;

        for(final Entry<MutableString, Session> entry : this.sessions.entrySet()) {

            if(entry.getValue().getExpiresAt() < now && this.sessions.remove(entry.getKey()) != null) {

                this.sessionCounter.decrementAndGet();
                removedCounter++;
            }
        }

        if(removedCounter > 0) this.logger.info("Removed " + removedCounter + " expired sessions");
    }

    ///
}
