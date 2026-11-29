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
    private final Pair<String, Integer> destinationAddress;
    private final boolean authenticated;
    private final int keepAliveDuration;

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
