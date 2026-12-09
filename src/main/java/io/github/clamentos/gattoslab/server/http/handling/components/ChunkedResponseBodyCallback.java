package io.github.clamentos.gattoslab.server.http.handling.components;

///
import io.github.clamentos.gattoslab.datastructures.StreamWriter;

///..
import java.io.IOException;

///
@FunctionalInterface

///
public interface ChunkedResponseBodyCallback {

    ///
    public void writeBody(final StreamWriter writer) throws IOException;

    ///
}
