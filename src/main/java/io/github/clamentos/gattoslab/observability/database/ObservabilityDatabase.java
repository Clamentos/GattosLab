package io.github.clamentos.gattoslab.observability.database;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.observability.logging.entities.LogEvent;
import io.github.clamentos.gattoslab.observability.metrics.entities.RequestMetricsEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.SystemMetricsEntity;
import io.github.clamentos.gattoslab.observability.search.SearchFilter;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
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
    public List<String> readLogs(final SearchFilter searchFilter) throws IOException {

        final List<String> strings = searchFilter.getStrings();
        final long startTime = searchFilter.getStartTime();
        final long endTime = searchFilter.getEndTime();
        final String severity = strings.get(0);
        final String threadPattern = strings.get(1);
        final String loggerPattern = strings.get(2);
        final String messagePattern = strings.get(3);
        final String exceptionClassPattern = strings.get(4);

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
    public List<RequestMetricsEntity> readRequests(final SearchFilter searchFilter) throws IOException {

        final List<String> strings = searchFilter.getStrings();
        final long startTime = searchFilter.getStartTime();
        final long endTime = searchFilter.getEndTime();
        final String isUnknown = strings.get(0);
        final String userAgentPattern = strings.get(1);
        final String uriPattern = strings.get(2);
        final String domainPattern = strings.get(3);
        final String remoteAddressPattern = strings.get(4);

        final List<String> records = this.fetch(startTime, endTime, requestMetricsDirectory, line -> {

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
        });

        final int length = records.size();
        final List<RequestMetricsEntity> entities = new ArrayList<>(length);

        for(int i = 0; i < length; i++) {

            final List<String> splits = GenericUtils.fastSplit(records.get(i), ApplicationProperties.FIELD_SEPARATOR);

            entities.add(new RequestMetricsEntity(

                Long.parseLong(splits.get(0)),
                Integer.parseInt(splits.get(1)),
                splits.get(2),
                splits.get(3),
                splits.get(4),
                Boolean.parseBoolean(splits.get(5)),
                Short.parseShort(splits.get(6)),
                Boolean.parseBoolean(splits.get(7)),
                InetAddress.ofLiteral(splits.get(8))
            ));
        }

        return entities;
    }

    ///..
    public List<SystemMetricsEntity> readSystemMetrics(final SearchFilter searchFilter) throws IOException {

        final long startTime = searchFilter.getStartTime();
        final long endTime = searchFilter.getEndTime();

        final List<String> records = this.fetch(startTime, endTime, systemMetricsDirectory, line -> {

            final List<String> metrics = GenericUtils.fastSplit(line, ApplicationProperties.FIELD_SEPARATOR);
            final long requestTimestamp = Long.parseLong(metrics.get(0));

            return requestTimestamp >= startTime && requestTimestamp <= endTime;
        });

        final int length = records.size();
        final List<SystemMetricsEntity> entities = new ArrayList<>(length);

        for(int i = 0; i < length; i++) {

            final List<String> splits = GenericUtils.fastSplit(records.get(i), ApplicationProperties.FIELD_SEPARATOR);

            entities.add(new SystemMetricsEntity(

                Long.parseLong(splits.get(0)),
                Long.parseLong(splits.get(1)),
                Long.parseLong(splits.get(2)),
                Long.parseLong(splits.get(3)),
                Long.parseLong(splits.get(4)),
                Long.parseLong(splits.get(5)),
                Long.parseLong(splits.get(6)),
                Long.parseLong(splits.get(7)),
                Long.parseLong(splits.get(8)),
                Long.parseLong(splits.get(9)),
                Long.parseLong(splits.get(10)),
                Long.parseLong(splits.get(11)),
                Long.parseLong(splits.get(12)),
                Long.parseLong(splits.get(13)),
                Long.parseLong(splits.get(14)),
                Long.parseLong(splits.get(15)),
                Long.parseLong(splits.get(16)),
                Long.parseLong(splits.get(17)),
                Long.parseLong(splits.get(18)),
                Long.parseLong(splits.get(19)),
                Long.parseLong(splits.get(20))
            ));
        }

        return entities;
    }

    ///.
    private List<String> fetch(final long startTime, final long endTime, final ObservabilityDirectory<?> directory, final Predicate<String> filter)
    throws IOException {

        final List<String> filteredRecords = new ArrayList<>(256);

        final CharsetDecoder decoder = StandardCharsets.ISO_8859_1

            .newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        ;

        try(final Stream<Path> files = Files.list(directory.getDirectory())) {

            final List<Path> filteredFiles = this.filterFiles(directory, files, startTime, endTime);
            final int length = filteredFiles.size();

            for(int i = 0; i < length; i++) {

                try(final BufferedReader reader = new BufferedReader(new InputStreamReader(Files.newInputStream(filteredFiles.get(i)), decoder))) {

                    String line;

                    while((line = reader.readLine()) != null) {

                        if(filter.test(line)) filteredRecords.add(line);
                    }
                }

                decoder.reset();
            }
        }

        catch(final NoSuchFileException _) {

            return new ArrayList<>(1);
        }

        return filteredRecords;
    }

    ///..
    private List<Path> filterFiles(final ObservabilityDirectory<?> directory, final Stream<Path> files, final long startTime, final long endTime) {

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
        .sorted()
        .toList();
    }

    ///
}
