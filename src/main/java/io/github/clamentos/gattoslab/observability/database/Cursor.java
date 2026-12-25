package io.github.clamentos.gattoslab.observability.database;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

///
public final class Cursor<T> implements Closeable {

    ///
    private final BufferedReader[] readers;
    private final Predicate<List<String>> filter;
    private final Function<List<String>, T> parser;

    ///
    public Cursor(final BufferedReader[] readers, final Predicate<List<String>> filter, final Function<List<String>, T> parser) {

        this.readers = readers;
        this.filter = filter;
        this.parser = parser;
    }

    ///
    public T getNext() throws IOException {

        for(final BufferedReader reader : this.readers) {

            String line;

            while((line = reader.readLine()) != null) {

                final List<String> splits = GenericUtils.fastSplit(line, ApplicationProperties.FIELD_SEPARATOR);
                if(filter.test(splits)) return this.parser.apply(splits);
            }
        }

        return null;
    }

    ///..
    public List<T> getAll() throws IOException {

        final List<T> entities = new ArrayList<>(128);
        T entity;

        while((entity = this.getNext()) != null) {

            entities.add(entity);
        }

        return entities;
    }

    ///..
    @Override
    public void close() throws IOException {

        IOException exceptionMaybe = null;
        int exceptionCount = 0;

        for(final BufferedReader reader : this.readers) {

            try {

                reader.close();
            }

            catch(final IOException exc) {

                if(exceptionMaybe == null) exceptionMaybe = exc;
                exceptionCount++;
            }
        }

        if(exceptionCount > 0) throw new IOException("Could not close all readers, " + exceptionCount + " errors", exceptionMaybe);
    }

    ///
}
