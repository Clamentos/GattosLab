package io.github.clamentos.gattoslab.datastructures;

///
import java.util.Objects;

///..
import lombok.AllArgsConstructor;
import lombok.Getter;

///
@AllArgsConstructor
@Getter

///
public class Pair<A, B> {

    ///
    private final A a;
    private final B b;

    ///
    @Override
    public boolean equals(final Object other) {

        if(other == this) return true;

        if(other instanceof final Pair<?, ?> casted) {

            return Objects.equals(casted.a, this.a) && Objects.equals(casted.b, this.b);
        }

        return false;
    }

    ///..
    @Override
    public int hashCode() {

        int hash = 1;

        hash = (hash * 31) + Objects.hashCode(this.a);
        hash = (hash * 31) + Objects.hashCode(this.b);

        return hash;
    }

    ///
}
