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
import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;

///..
import lombok.Getter;

///
@Getter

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
    public Cursor<List<String>> readLogs(final SearchFilter searchFilter) throws IOException {

        final long startTime = searchFilter.getStartTime();
        final long endTime = searchFilter.getEndTime();

        final BufferedReader[] readers = this.createReaders(startTime, endTime, this.logsDirectory);
        final List<String> searchFilterArguments = searchFilter.getStrings();

        final String severity = searchFilterArguments.get(0);
        final String threadPattern = searchFilterArguments.get(1);
        final String loggerPattern = searchFilterArguments.get(2);
        final String messagePattern = searchFilterArguments.get(3);
        final String exceptionClassPattern = searchFilterArguments.get(4);

        return new Cursor<>(

            readers,

            log -> {

                final long logTimestamp = Long.parseLong(log.get(1));

                final boolean isExcluded =

                    (logTimestamp < startTime || logTimestamp > endTime) ||
                    (!severity.isEmpty() && !log.get(2).equals(severity)) ||
                    (!threadPattern.isEmpty() && !log.get(3).contains(threadPattern)) ||
                    (!loggerPattern.isEmpty() && !log.get(4).contains(loggerPattern)) ||
                    (!messagePattern.isEmpty() && !log.get(5).contains(messagePattern)) ||
                    (!exceptionClassPattern.isEmpty() && !log.get(6).contains(exceptionClassPattern))
                ;

                return !isExcluded;
            },

            Function.identity()
        );
    }

    ///..
    public Cursor<RequestMetricsEntity> readRequests(final SearchFilter searchFilter) throws IOException {

        final long startTime = searchFilter.getStartTime();
        final long endTime = searchFilter.getEndTime();

        final BufferedReader[] readers = this.createReaders(startTime, endTime, this.requestMetricsDirectory);
        final List<String> searchFilterArguments = searchFilter.getStrings();

        final String isUnknown = searchFilterArguments.get(0);
        final String userAgentPattern = searchFilterArguments.get(1);
        final String uriPattern = searchFilterArguments.get(2);
        final String domainPattern = searchFilterArguments.get(3);
        final String remoteAddressPattern = searchFilterArguments.get(4);

        return new Cursor<>(

            readers,

            request -> {

                final long requestTimestamp = Long.parseLong(request.get(1));

                final boolean isExcluded =

                    (requestTimestamp < startTime || requestTimestamp > endTime) ||
                    (!isUnknown.isEmpty() && !isUnknown.equals(request.get(6))) ||
                    (!userAgentPattern.isEmpty() && !request.get(5).contains(userAgentPattern)) ||
                    (!uriPattern.isEmpty() && !request.get(4).contains(uriPattern)) ||
                    (!domainPattern.isEmpty() && !request.get(3).contains(domainPattern)) ||
                    (!remoteAddressPattern.isEmpty() && !request.get(9).contains(remoteAddressPattern))
                ;

                return !isExcluded;
            },

            request -> new RequestMetricsEntity(

                Long.parseLong(request.get(0)),
                Long.parseLong(request.get(1)),
                Integer.parseInt(request.get(2)),
                request.get(3),
                request.get(4),
                request.get(5),
                request.get(6).charAt(0) == 'Y',
                Short.parseShort(request.get(7)),
                request.get(8).charAt(0) == 'Y',
                InetAddress.ofLiteral(request.get(9))
            )
        );
    }

    ///..
    public Cursor<SystemMetricsEntity> readSystemMetrics(final SearchFilter searchFilter) throws IOException {

        final long startTime = searchFilter.getStartTime();
        final long endTime = searchFilter.getEndTime();

        final BufferedReader[] readers = this.createReaders(startTime, endTime, this.systemMetricsDirectory);

        return new Cursor<>(

            readers,

            metric -> {

                final long requestTimestamp = Long.parseLong(metric.get(0));
                return requestTimestamp >= startTime && requestTimestamp <= endTime;
            },

            metric -> new SystemMetricsEntity(

                Long.parseLong(metric.get(0)),
                Long.parseLong(metric.get(1)),
                Long.parseLong(metric.get(2)),
                Long.parseLong(metric.get(3)),
                Long.parseLong(metric.get(4)),
                Long.parseLong(metric.get(5)),
                Long.parseLong(metric.get(6)),
                Long.parseLong(metric.get(7)),
                Long.parseLong(metric.get(8)),
                Long.parseLong(metric.get(9)),
                Long.parseLong(metric.get(10)),
                Long.parseLong(metric.get(11)),
                Long.parseLong(metric.get(12)),
                Long.parseLong(metric.get(13)),
                Long.parseLong(metric.get(14)),
                Long.parseLong(metric.get(15)),
                Long.parseLong(metric.get(16)),
                Long.parseLong(metric.get(17)),
                this.parsePlural(metric.get(18)),
                this.parsePlural(metric.get(19)),
                this.parsePlural(metric.get(20))
            )
        );
    }

    ///.
    private BufferedReader[] createReaders(final long startTime, final long endTime, final ObservabilityDirectory<?> directory) throws IOException {

        final List<Path> files = this.filterFiles(startTime, endTime, directory);
        final int length = files.size();
        final BufferedReader[] readers = new BufferedReader[length];

        for(int i = 0; i < length; i++) {

            readers[i] = Files.newBufferedReader(files.get(i), StandardCharsets.ISO_8859_1);
        }

        return readers;
    }

    ///..
    private List<Path> filterFiles(final long startTime, final long endTime, final ObservabilityDirectory<?> directory) throws IOException {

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

        try(final Stream<Path> files = Files.list(directory.getDirectory())) {

            return files.filter(file -> {

                final String pathString = file.getFileName().toString();
                return pathString.compareTo(fileStart) >= 0 && pathString.compareTo(fileEnd) <= 0;
            })
            .sorted()
            .toList();
        }

        catch(final UncheckedIOException exc) {

            throw new IOException(exc);
        }
    }

    ///..
    private List<Pair<String, Long>> parsePlural(final String line) {

        final List<String> splits = GenericUtils.fastSplit(line, ApplicationProperties.ARRAY_SEPARATOR);
        final int length = splits.size();
        final List<Pair<String, Long>> pairs = new ArrayList<>(length);

        for(int i = 0; i < length; i++) {

            final List<String> keyValue = GenericUtils.fastSplit(splits.get(i), ApplicationProperties.KEY_VALUE_SEPARATOR);
            pairs.add(new Pair<>(keyValue.get(0), Long.parseLong(keyValue.get(1))));
        }

        return pairs;
    }

    ///
}
