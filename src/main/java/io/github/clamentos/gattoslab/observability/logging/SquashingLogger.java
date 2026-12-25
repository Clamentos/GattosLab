package io.github.clamentos.gattoslab.observability.logging;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.FastAtomicCounter;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.OneTimeCloseable;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.scheduling.BatchScheduler;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;

///
public class SquashingLogger extends OneTimeCloseable {

    ///
    private final Logger logger;

    ///..
    private final Map<String, Pair<FastAtomicCounter, Long>> events;
    private final DateTimeFormatter dateTimeFormatter;

    ///
    public SquashingLogger(final ApplicationProperties applicationProperties, final BatchScheduler batchScheduler) {

        this.logger = new Logger();

        this.events = new ConcurrentHashMap<>();
        this.dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS '['VV']'");

        batchScheduler.schedule(this::logTask, "gattos-lab-squashed-logs-task", applicationProperties.getSquashingLoggerLogCron());
    }

    ///
    public void warning(final String key) {

        this.events.computeIfAbsent(key, _ -> new Pair<>(new FastAtomicCounter(), System.currentTimeMillis())).getA().increment();
    }

    ///.
    @Override
    protected void doClose() {

        this.logger.info("Begin shutdown...");
        this.logTask(0);
        this.logger.info("End shutdown");
    }

    ///.
    private void logTask(final long now) {

        final MutableString mutableString = new MutableString(256);

        for(final Entry<String, Pair<FastAtomicCounter, Long>> event : this.events.entrySet()) {

            final String eventKey = event.getKey();
            final int messageTemplateLength = eventKey.length();

            for(int i = 0; i < messageTemplateLength; i++) {

                final char currentChar = eventKey.charAt(i);

                if(currentChar == ApplicationProperties.LOG_SQUASH_COUNTS_CHAR) mutableString.append(Long.toString(event.getValue().getA().get()));
                else mutableString.append(currentChar);
            }

            final ZonedDateTime firstEventDate = ZonedDateTime.ofInstant(Instant.ofEpochMilli(event.getValue().getB()), GenericUtils.DEFAULT_ZONE_ID);

            mutableString.append(" (original date: ");
            mutableString.append(this.dateTimeFormatter.format(firstEventDate));
            mutableString.append(')');

            this.logger.warning(mutableString.toString());

            this.events.remove(eventKey);
            mutableString.clear();
        }
    }

    ///
}
