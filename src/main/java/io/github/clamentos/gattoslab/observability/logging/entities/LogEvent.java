package io.github.clamentos.gattoslab.observability.logging.entities;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.datastructures.interfaces.Entity;
import io.github.clamentos.gattoslab.datastructures.interfaces.Resettable;
import io.github.clamentos.gattoslab.observability.logging.LoggerRoot;
import io.github.clamentos.gattoslab.observability.logging.entities.components.LogSeverity;

///..
import java.io.IOException;

///..
import lombok.Getter;
import lombok.Setter;

///
@Getter
@Setter

///
public final class LogEvent implements Resettable, Entity {

    ///
    private long id;
    private long timestamp;
    private LogSeverity severity;
    private String thread;
    private String logger;
    private String message;
    private Throwable exception;

    ///
    @Override
    public void reset() {

        this.severity = null;
        this.thread = null;
        this.logger = null;
        this.message = null;
        this.exception = null;
    }

    ///..
    @Override
    public void stream(final StreamWriter writer) throws IOException {

        final String exceptionString;

        if(this.exception != null) {

            LoggerRoot.EXCEPTION_STRING_WRITER.getBuffer().setLength(0);

            this.exception.printStackTrace(LoggerRoot.EXCEPTION_PRINT_WRITER);
            exceptionString = LoggerRoot.EXCEPTION_STRING_WRITER.toString();
        }

        else {

            exceptionString = "";
        }

        writer.write(Long.toString(this.id));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.timestamp));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(this.severity.getValue());
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(String.valueOf(this.thread));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(this.logger);
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.writeForObservability(String.valueOf(this.message));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.writeForObservability(exceptionString);
    }

    ///
}
