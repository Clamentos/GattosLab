package io.github.clamentos.gattoslab.server.http.handling.components.resources;

///
public sealed interface Resource permits Api, StaticResource {

    ///
    public boolean isAuthenticated();

    ///
}
