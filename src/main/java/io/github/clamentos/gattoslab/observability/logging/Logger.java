package io.github.clamentos.gattoslab.observability.logging;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;

///
public final class Logger {

    ///
    private final LoggerRoot loggerRoot;

    ///..
    private final String name;

    ///
    public Logger() {

        final Class<?> callerClass = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk(frames -> frames

            .skip(1)
            .findFirst()
            .map(StackWalker.StackFrame::getDeclaringClass)
            .orElse(null)
        );

        this(callerClass != null ? callerClass.getSimpleName() : ApplicationProperties.UNKNOWN_LOGGER_PLACEHOLDER);
    }

    ///..
    public Logger(final String name) {

        this.loggerRoot = LoggerRoot.getInstance();
        this.name = name;
    }

    ///
    public void info(final String message) {

        this.loggerRoot.info(this.name, message);
    }

    ///..
    public void warning(final String message) {

        this.loggerRoot.warning(this.name, message, null);
    }

    ///..
    public void error(final String message) {

        this.loggerRoot.error(this.name, message, null);
    }

    ///..
    public void error(final String message, final Throwable exception) {

        this.loggerRoot.error(this.name, message, exception);
    }

    ///
}
