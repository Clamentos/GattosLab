package io.github.clamentos.gattoslab.datastructures;

///
import io.github.clamentos.gattoslab.datastructures.interfaces.Entity;

///..
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;

///
public final class TemporalList<T extends Entity> extends AbstractList<T> {

    ///
    private final List<T> elements;
    private T maximum;

    ///
    public TemporalList() {

        this.elements = new ArrayList<>();
        this.maximum = null;
    }

    ///
    @Override
    public int size() {

        return this.elements.size();
    }

    ///..
    @Override
    public T get(final int index) {

        return this.elements.get(index);
    }

    ///..
    @Override
    public boolean add(final T element) {

        if(this.maximum == null || (element.getTimestamp() - this.maximum.getTimestamp()) >= 0) {

            this.elements.add(element);
            this.maximum = element;
        }

        else {

            final int limit = this.size() - 2;

            for(int i = limit; i >= 0; i--) {

                if((element.getTimestamp() - this.get(i).getTimestamp()) >= 0) {

                    this.elements.add(i + 1, element);
                    break;
                }
            }
        }

        return true;
    }

    ///..
    @Override
    public boolean equals(final Object other) {

        return super.equals(other);
    }

    ///..
    @Override
    public int hashCode() {

        return super.hashCode();
    }

    ///
}
