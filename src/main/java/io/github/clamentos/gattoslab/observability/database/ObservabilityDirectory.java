package io.github.clamentos.gattoslab.observability.database;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.StreamWriter;
import io.github.clamentos.gattoslab.datastructures.TemporalList;
import io.github.clamentos.gattoslab.datastructures.interfaces.Entity;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.LoggerRoot;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Stream;

///..
import lombok.Getter;

///
public final class ObservabilityDirectory<T extends Entity> {

    ///
    private final Logger logger;

    ///..
    @Getter
    private final Path directory;

    private final String name;
    private final String extension;

    ///
    public ObservabilityDirectory(final Logger logger, final Path fullPath) {

        this.logger = logger;
        this.directory = fullPath.getParent();

        final String fileName = fullPath.getFileName().toString();
        final int index = fileName.indexOf('.');

        if(index != -1) {

            this.name = fileName.substring(0, index) + "_";
            this.extension = fileName.substring(index, fileName.length());
        }

        else {

            this.name = fileName.isEmpty() ? "" : fileName;
            this.extension = "";
        }
    }

    ///
    public void write(final List<T> entities) throws IOException {

        final int length = entities.size();

        if(length > 1) {

            final Map<Long, List<T>> entitiesByTheHour = HashMap.newHashMap(2);

            for(int i = 0; i < length; i++) {

                final T entity = entities.get(i);
                final long timestamp = entity.getTimestamp();

                entitiesByTheHour.computeIfAbsent(timestamp - (timestamp % 3_600_000), _ -> new TemporalList<>()).add(entity);
            }

            for(final Entry<Long, List<T>> entry : entitiesByTheHour.entrySet()) {

                final List<T> groupedEntities = entry.getValue();
                this.write(groupedEntities, LocalDateTime.ofInstant(Instant.ofEpochMilli(entry.getKey()), GenericUtils.DEFAULT_ZONE_ID));
            }
        }

        else {

            final long timestamp = entities.get(0).getTimestamp();
            this.write(entities, LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), GenericUtils.DEFAULT_ZONE_ID));
        }
    }

    ///..
    public int deleteAll(final LocalDateTime boundaryDate) throws IOException {

        try(final Stream<Path> files = Files.list(directory)) {

            final String boundaryFilePath = this.composePath(boundaryDate).toString();
            int deletedCounter = 0;

            for(final Path file : files.filter(file -> file.toString().compareTo(boundaryFilePath) < 0).toArray(Path[]::new)) {

                deletedCounter += this.delete(file);
            }

            return deletedCounter;
        }

        catch(final NoSuchFileException _) {

            return 0;
        }
    }

    ///..
    public Path composePath(final LocalDateTime dateTime) {

        final String month = dateTime.getMonthValue() < 10 ? ("0" + dateTime.getMonthValue()) : Integer.toString(dateTime.getMonthValue());
        final String day = dateTime.getDayOfMonth() < 10 ? ("0" + dateTime.getDayOfMonth()) : Integer.toString(dateTime.getDayOfMonth());
        final String hour = dateTime.getHour() < 10 ? ("0" + dateTime.getHour()) : Integer.toString(dateTime.getHour());

        final String date = dateTime.getYear() + "-" + month + "-" + day + "T" + hour;
        return Path.of(this.directory.toString(), this.name + date + this.extension);
    }

    ///.
    private void write(final List<T> entities, final LocalDateTime window) throws IOException {

        final int length = entities.size();

        try(final StreamWriter writer = this.openForWrite(window)) {

            for(int i = 0; i < length; i++) {

                entities.get(i).stream(writer);
                writer.write('\n');
            }
        }
    }

    ///..
    private int delete(final Path file) {

        try {

            Files.delete(file);
            return 1;
        }

        catch(final IOException exc) {

            final String message = "Could not delete file " + file;

            if(this.logger != null) this.logger.error(message, exc);
            else LoggerRoot.logStderr(message, exc);

            return 0;
        }
    }

    ///..
    private StreamWriter openForWrite(final LocalDateTime window) throws IOException {

        Files.createDirectories(this.directory);

        return new StreamWriter(

            Files.newOutputStream(this.composePath(window), StandardOpenOption.CREATE, StandardOpenOption.APPEND),
            ApplicationProperties.DEFAULT_STREAM_WRITER_BUFFER_SIZE
        );
    }

    ///
}
