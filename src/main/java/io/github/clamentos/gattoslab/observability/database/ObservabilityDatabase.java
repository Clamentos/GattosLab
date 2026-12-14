package io.github.clamentos.gattoslab.observability.database;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.observability.logging.entities.LogEvent;
import io.github.clamentos.gattoslab.observability.metrics.entities.RequestMetricsEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.SystemMetricsEntity;
import io.github.clamentos.gattoslab.observability.search.SearchFilter;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

///
public final class ObservabilityDatabase {

    ///
    private final ObservabilityDirectory<LogEvent> logsDirectory;
    private final ObservabilityDirectory<RequestMetricsEntity> requestMetricsDirectory;
    private final ObservabilityDirectory<SystemMetricsEntity> systemMetricsDirectory;

    ///
    public ObservabilityDatabase(

        final ObservabilityDirectory<LogEvent> logsDirectory,
        final ObservabilityDirectory<RequestMetricsEntity> requestMetricsDirectory,
        final ObservabilityDirectory<SystemMetricsEntity> systemMetricsDirectory
    ) {

        this.logsDirectory = logsDirectory;
        this.requestMetricsDirectory = requestMetricsDirectory;
        this.systemMetricsDirectory = systemMetricsDirectory;
    }

    ///
    public Stream<String> readLogs(final SearchFilter searchFilter) throws IOException {

        final long startTime = searchFilter.getStartTime();
        final long endTime = searchFilter.getEndTime();

        final List<String> searchFilterArguments = searchFilter.getStrings();

        final String severity = searchFilterArguments.get(0);
        final String threadPattern = searchFilterArguments.get(1);
        final String loggerPattern = searchFilterArguments.get(2);
        final String messagePattern = searchFilterArguments.get(3);
        final String exceptionClassPattern = searchFilterArguments.get(4);

        return this.fetch(startTime, endTime, logsDirectory, line -> {

            final List<String> log = GenericUtils.fastSplit(line, ApplicationProperties.FIELD_SEPARATOR);
            final long logTimestamp = Long.parseLong(log.get(0));

            final boolean isExcluded =

                (logTimestamp < startTime || logTimestamp > endTime) ||
                (!severity.isEmpty() && !log.get(1).equals(severity)) ||
                (!threadPattern.isEmpty() && !log.get(2).contains(threadPattern)) ||
                (!loggerPattern.isEmpty() && !log.get(3).contains(loggerPattern)) ||
                (!messagePattern.isEmpty() && !log.get(4).contains(messagePattern)) ||
                (!exceptionClassPattern.isEmpty() && !log.get(5).contains(exceptionClassPattern))
            ;

            return !isExcluded;
        });
    }

    ///..
    public Stream<RequestMetricsEntity> readRequests(final SearchFilter searchFilter) throws IOException {

        final long startTime = searchFilter.getStartTime();
        final long endTime = searchFilter.getEndTime();

        final List<String> searchFilterArguments = searchFilter.getStrings();

        final String isUnknown = searchFilterArguments.get(0);
        final String userAgentPattern = searchFilterArguments.get(1);
        final String uriPattern = searchFilterArguments.get(2);
        final String domainPattern = searchFilterArguments.get(3);
        final String remoteAddressPattern = searchFilterArguments.get(4);

        return this.fetch(startTime, endTime, requestMetricsDirectory, line -> {

            final List<String> request = GenericUtils.fastSplit(line, ApplicationProperties.FIELD_SEPARATOR);
            final long requestTimestamp = Long.parseLong(request.get(0));

            final boolean isExcluded =

                (requestTimestamp < startTime || requestTimestamp > endTime) ||
                (!isUnknown.isEmpty() && !isUnknown.equals(request.get(5))) ||
                (!userAgentPattern.isEmpty() && !request.get(4).contains(userAgentPattern)) ||
                (!uriPattern.isEmpty() && !request.get(3).contains(uriPattern)) ||
                (!domainPattern.isEmpty() && !request.get(2).contains(domainPattern)) ||
                (!remoteAddressPattern.isEmpty() && !request.get(8).contains(remoteAddressPattern))
            ;

            return !isExcluded;
        })
        .map(line -> {

            final List<String> entityComponents = GenericUtils.fastSplit(line, ApplicationProperties.FIELD_SEPARATOR);

            return new RequestMetricsEntity(

                Long.parseLong(entityComponents.get(0)),
                Integer.parseInt(entityComponents.get(1)),
                entityComponents.get(2),
                entityComponents.get(3),
                entityComponents.get(4),
                Boolean.parseBoolean(entityComponents.get(5)),
                Short.parseShort(entityComponents.get(6)),
                Boolean.parseBoolean(entityComponents.get(7)),
                InetAddress.ofLiteral(entityComponents.get(8))
            );
        });
    }

    ///..
    public Stream<SystemMetricsEntity> readSystemMetrics(final SearchFilter searchFilter) throws IOException {

        final long startTime = searchFilter.getStartTime();
        final long endTime = searchFilter.getEndTime();

        return this.fetch(startTime, endTime, systemMetricsDirectory, line -> {

            final List<String> metrics = GenericUtils.fastSplit(line, ApplicationProperties.FIELD_SEPARATOR);
            final long requestTimestamp = Long.parseLong(metrics.get(0));

            return requestTimestamp >= startTime && requestTimestamp <= endTime;
        })
        .map(line -> {

            final List<String> entityComponents = GenericUtils.fastSplit(line, ApplicationProperties.FIELD_SEPARATOR);

            final List<Pair<String, Long>> connectionOpenedEventCounters = this.parseConnectionCounters(GenericUtils.fastSplit(

                entityComponents.get(19),
                ApplicationProperties.ARRAY_SEPARATOR
            ));

            final List<Pair<String, Long>> connectionClosedEventCounters = this.parseConnectionCounters(GenericUtils.fastSplit(

                entityComponents.get(20),
                ApplicationProperties.ARRAY_SEPARATOR
            ));

            return new SystemMetricsEntity(

                Long.parseLong(entityComponents.get(0)),
                Long.parseLong(entityComponents.get(1)),
                Long.parseLong(entityComponents.get(2)),
                Long.parseLong(entityComponents.get(3)),
                Long.parseLong(entityComponents.get(4)),
                Long.parseLong(entityComponents.get(5)),
                Long.parseLong(entityComponents.get(6)),
                Long.parseLong(entityComponents.get(7)),
                Long.parseLong(entityComponents.get(8)),
                Long.parseLong(entityComponents.get(9)),
                Long.parseLong(entityComponents.get(10)),
                Long.parseLong(entityComponents.get(11)),
                Long.parseLong(entityComponents.get(12)),
                Long.parseLong(entityComponents.get(13)),
                Long.parseLong(entityComponents.get(14)),
                Long.parseLong(entityComponents.get(15)),
                Long.parseLong(entityComponents.get(16)),
                Long.parseLong(entityComponents.get(17)),
                Long.parseLong(entityComponents.get(18)),
                connectionOpenedEventCounters,
                connectionClosedEventCounters
            );
        });
    }

    ///.
    private Stream<String> fetch(final long startTime, final long endTime, final ObservabilityDirectory<?> directory, final Predicate<String> filter)
    throws IOException {

        try {

            return this.filterFiles(directory, Files.list(directory.getDirectory()), startTime, endTime).flatMap(file -> {

                try {

                    return Files.lines(file, StandardCharsets.ISO_8859_1);
                }

                catch(final IOException exc) {

                    throw new UncheckedIOException(exc);
                }
            })
            .filter(filter);
        }

        catch(final UncheckedIOException exc) {

            throw new IOException(exc);
        }

        catch(final NoSuchFileException _) {

            return Stream.empty();
        }
    }

    ///..
    private Stream<Path> filterFiles(final ObservabilityDirectory<?> directory, final Stream<Path> files, final long startTime, final long endTime) {

        final long startTimeFilterClamped = Math.max(startTime, GenericUtils.MIN_ISO_DATE_TIMESTAMP);
        final long endTimeFilterClamped = Math.min(endTime, GenericUtils.MAX_ISO_DATE_TIMESTAMP);

        final String fileStart = directory.composePath(LocalDateTime.ofInstant(

            Instant.ofEpochMilli(startTimeFilterClamped),
            GenericUtils.DEFAULT_ZONE_ID

        )).getFileName().toString();

        final String fileEnd = directory.composePath(LocalDateTime.ofInstant(

            Instant.ofEpochMilli(endTimeFilterClamped),
            GenericUtils.DEFAULT_ZONE_ID

        )).getFileName().toString();

        return files.filter(path -> {

            final String pathString = path.getFileName().toString();
            return pathString.compareTo(fileStart) >= 0 && pathString.compareTo(fileEnd) <= 0;
        })
        .sorted();
    }

    ///..
    private List<Pair<String, Long>> parseConnectionCounters(final List<String> splits) {

        final List<Pair<String, Long>> counters = new ArrayList<>();

        for(final String split : splits) {

            final List<String> keyValue = GenericUtils.fastSplit(split, ApplicationProperties.KEY_VALUE_SEPARATOR);
            counters.add(new Pair<>(keyValue.get(0), Long.parseLong(keyValue.get(1))));
        }

        return counters;
    }

    ///
}
