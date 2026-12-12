package io.github.clamentos.gattoslab.security.components;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.MutableString;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.datastructures.interfaces.Streamable;
import io.github.clamentos.gattoslab.utils.Hasher;

///..
import java.io.IOException;
import java.util.Base64;

///..
import lombok.AllArgsConstructor;
import lombok.Getter;

///
@AllArgsConstructor
@Getter

///
public final class Session implements Streamable {

    ///
    private final MutableString sessionId;
    private final String fingerprint;
    private final long expiresAt;

    ///
    @Override
    public void stream(final StreamWriter writer) throws IOException {

        writer.write(Base64.getEncoder().encode(Hasher.hash(Base64.getDecoder().decode(this.sessionId.getBytes()))));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(String.valueOf(this.fingerprint));
        writer.write(ApplicationProperties.FIELD_SEPARATOR);
        writer.write(Long.toString(this.expiresAt));
    }

    ///
}
