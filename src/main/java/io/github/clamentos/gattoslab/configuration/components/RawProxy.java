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
public sealed class RawProxy permits HttpProxy {

    ///
    private final Pair<String, Integer> listeningAddress;
    private final Pair<String, Integer> destinationAddress;
    private final int keepAliveDuration;
    private final boolean isSsl;

    ///
    public RawProxy(final Pair<String, Integer> destinationAddress, final int keepAliveDuration) {

        this.listeningAddress = null;
        this.destinationAddress = destinationAddress;
        this.keepAliveDuration = keepAliveDuration;
        this.isSsl = false;
    }

    ///
    @Override
    public boolean equals(final Object other) {

        if(other == this) return true;

        if(other instanceof final RawProxy casted) {

            return Objects.equals(this.listeningAddress, casted.listeningAddress);
        }

        return false;
    }

    ///..
    @Override
    public int hashCode() {

        return Objects.hashCode(this.listeningAddress);
    }

    ///
}
