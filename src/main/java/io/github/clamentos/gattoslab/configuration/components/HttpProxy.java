package io.github.clamentos.gattoslab.configuration.components;

///
import io.github.clamentos.gattoslab.datastructures.Pair;

///..
import java.util.Objects;

///..
import lombok.AllArgsConstructor;
import lombok.Getter;

///
@AllArgsConstructor
@Getter

///
public final class HttpProxy {

    ///
    private final String domain;
    private final Pair<String, Integer> listeningAddress;
    private final Pair<String, Integer> destinationAddress;
    private final boolean authenticated;
    private final int keepAliveDuration;

    ///
    public HttpProxy(final String domain, final Pair<String, Integer> destinationAddress, final int keepAliveDuration) {

        this(domain, null, destinationAddress, false, keepAliveDuration);
    }

    ///..
    public HttpProxy(

        final Pair<String, Integer> sourceAddress,
        final Pair<String, Integer> listeningAddress,
        final boolean authenticated,
        final int keepAliveDuration
    ) {

        this(sourceAddress.getA() + ":" + sourceAddress.getB(), sourceAddress, listeningAddress, authenticated, keepAliveDuration);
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
