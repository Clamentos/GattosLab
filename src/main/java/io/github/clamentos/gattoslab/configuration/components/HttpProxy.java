package io.github.clamentos.gattoslab.configuration.components;

///
import io.github.clamentos.gattoslab.datastructures.Pair;

///..
import java.util.Objects;

///..
import lombok.Getter;

///
@Getter

///
public final class HttpProxy extends RawProxy {

    ///
    private final String domain;
    private final boolean isAuthenticated;

    ///
    public HttpProxy(final String domain, final Pair<String, Integer> destinationAddress, final int keepAliveDuration) {

        super(destinationAddress, keepAliveDuration);

        this.domain = domain;
        this.isAuthenticated = false;
    }

    ///..
    public HttpProxy(

        final String domain,
        final Pair<String, Integer> destinationAddress,
        final int keepAliveDuration,
        final boolean isAuthenticated
    ) {

        super(destinationAddress, keepAliveDuration);

        this.domain = domain;
        this.isAuthenticated = isAuthenticated;
    }

    ///
    @Override
    public boolean equals(final Object other) {

        if(other == this) return true;

        if(other instanceof final HttpProxy casted) {

            return Objects.equals(this.domain, casted.domain);
        }

        return false;
    }

    ///..
    @Override
    public int hashCode() {

        return Objects.hashCode(this.domain);
    }

    ///
}
