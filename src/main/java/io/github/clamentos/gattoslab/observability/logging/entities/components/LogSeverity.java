package io.github.clamentos.gattoslab.observability.logging.entities.components;

///
import java.nio.charset.StandardCharsets;

///..
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

///
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Getter

///
public enum LogSeverity {

    ///
    INFO("INFO".getBytes(StandardCharsets.ISO_8859_1)),
    WARNING("WARNING".getBytes(StandardCharsets.ISO_8859_1)),
    ERROR("ERROR".getBytes(StandardCharsets.ISO_8859_1));

    ///
    private final byte[] value;

    ///
}
