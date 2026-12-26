package io.github.clamentos.gattoslab.server.http.handling.components.resources;

///
import io.github.clamentos.gattoslab.server.http.handling.components.MimeType;

///..
import java.nio.file.Path;

///..
import lombok.AllArgsConstructor;
import lombok.Getter;

///
@AllArgsConstructor
@Getter

///
public final class StaticResource implements Resource {

    ///
    private final MimeType mimeType;
    private final Path diskPath;
    private final String cspHeaderValue;
    private final byte[] compressedContent;
    private final boolean isAttachment;
    private final boolean isAuthenticated;
    private final boolean isCacheable;

    ///
    @Override
    public String toString() {

        return StaticResource.class.getSimpleName();
    }

    ///
}
