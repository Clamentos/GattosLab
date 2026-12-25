package io.github.clamentos.gattoslab.observability;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.exceptions.Failure;
import io.github.clamentos.gattoslab.exceptions.HandlingException;
import io.github.clamentos.gattoslab.observability.database.Cursor;
import io.github.clamentos.gattoslab.observability.database.ObservabilityDatabase;
import io.github.clamentos.gattoslab.observability.database.ObservabilityDirectory;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.metrics.RequestMetricsService;
import io.github.clamentos.gattoslab.observability.metrics.SystemMetricsService;
import io.github.clamentos.gattoslab.observability.metrics.entities.RequestMetricsEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.SystemMetricsEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.aggregations.CrawlAggregationEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.aggregations.RemoteIpAddressAggregationEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.aggregations.RequestMetricsAggregationEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.aggregations.SystemMetricsAggregationEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.aggregations.UserAgentAggregationEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.chart.LineChartEntity;
import io.github.clamentos.gattoslab.observability.metrics.entities.chart.LineChartEntry;
import io.github.clamentos.gattoslab.observability.search.FilterFieldType;
import io.github.clamentos.gattoslab.observability.search.SearchFilter;
import io.github.clamentos.gattoslab.scheduling.BatchScheduler;
import io.github.clamentos.gattoslab.server.http.handling.components.ChunkedResponseBodyCallback;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpExchange;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpHeader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

///
public final class ObservabilityService {

    ///
    private final Logger logger;

    ///..
    private final RequestMetricsService requestMetricsService;
    private final SystemMetricsService systemMetricsService;
    private final ObservabilityDatabase observabilityDatabase;

    ///..
    private final Path ipv4BlocklistPath;
    private final Path ipv6BlocklistPath;

    ///
    public ObservabilityService(

        final ApplicationProperties applicationProperties,
        final BatchScheduler batchScheduler,
        final RequestMetricsService requestMetricsService,
        final SystemMetricsService systemMetricsService,
        final ObservabilityDatabase observabilityDatabase
    ) {

        this.logger = new Logger();

        this.requestMetricsService = requestMetricsService;
        this.systemMetricsService = systemMetricsService;
        this.observabilityDatabase = observabilityDatabase;

        this.ipv4BlocklistPath = applicationProperties.getIpv4BlocklistPath();
        this.ipv6BlocklistPath = applicationProperties.getIpv6BlocklistPath();

        batchScheduler.schedule(

            now -> this.retentionTask(now, applicationProperties.getObservabilityRetention()),
            "gattos-lab-observability-retention-task",
            applicationProperties.getObservabilityRetentionCron()
        );

        batchScheduler.schedule(this::createReportTask, "gattos-lab-blocklist-generation-task", applicationProperties.getBlocklistGenerationCron());
    }

    ///
    public void requestStarted() {

        this.systemMetricsService.requestStarted();
    }

    ///..
    public void requestEnded(final HttpExchange exchange) {

        this.requestMetricsService.requestEnded(exchange, exchange.getResponseStatus());
        this.systemMetricsService.requestMetricCreated();
    }

    ///..
    public void requestPartiallyEnded(final HttpExchange exchange) {

        this.requestMetricsService.requestEnded(exchange, HttpStatus.TRUNCATED);
        this.systemMetricsService.requestMetricCreated();
    }

    ///..
    public ChunkedResponseBodyCallback getLogs(final HttpExchange exchange) throws HandlingException, IOException {

        final SearchFilter filter = this.validateAndExtractFilter(

            exchange,
            FilterFieldType.RANGE_START,
            FilterFieldType.RANGE_END,
            FilterFieldType.STRING,
            FilterFieldType.STRING,
            FilterFieldType.STRING,
            FilterFieldType.STRING,
            FilterFieldType.STRING
        );

        final Cursor<List<String>> cursor = this.observabilityDatabase.readLogs(filter);

        return writer -> {

            List<String> logEntity;

            while((logEntity = cursor.getNext()) != null) {

                final int length = logEntity.size() - 1;

                for(int i = 0; i < length; i++) {

                    writer.write(logEntity.get(i));
                    writer.write(ApplicationProperties.FIELD_SEPARATOR);
                }

                writer.write(logEntity.getLast());
                writer.write('\n');
            }

            cursor.close();
        };
    }

    ///..
    public ChunkedResponseBodyCallback getRequestMetrics(final HttpExchange exchange) throws HandlingException, IOException {

        final SearchFilter filter = this.validateAndExtractFilter(

            exchange,
            FilterFieldType.RANGE_START,
            FilterFieldType.RANGE_END,
            FilterFieldType.BUCKET_SIZE
        );

        final long startTimestamp = filter.getStartTime();
        final long endTimestamp = filter.getEndTime();
        final long bucketSize = filter.getBucketSize();

        filter.setStrings(List.of("", "", "", "", ""));

        final Cursor<RequestMetricsEntity> cursor = this.observabilityDatabase.readRequests(filter);
        final List<RequestMetricsEntity> requests = cursor.getAll();

        cursor.close();

        final Map<Long, Map<String, RequestMetricsAggregationEntity>> aggregationMap = new HashMap<>();
        final Set<String> allStatuses = new HashSet<>();
        final int length = requests.size();

        for(int i = 0; i < length; i++) {

            final RequestMetricsEntity entity = requests.get(i);
            final long timestamp = entity.getTimestamp();
            final String status = HttpStatus.decode(entity.getHttpStatus()).toString();

            final RequestMetricsAggregationEntity aggregation = aggregationMap

                .computeIfAbsent(timestamp - (timestamp % bucketSize), _ -> new HashMap<>())
                .computeIfAbsent(status, _ -> new RequestMetricsAggregationEntity())
            ;

            aggregation.update(entity.getLatency());
            allStatuses.add(status);
        }

        final long minNormalizedBucket = startTimestamp - (startTimestamp % bucketSize);
        final long maxNormalizedBucket = endTimestamp - (endTimestamp % bucketSize);
        final int timelineLength = (int)((maxNormalizedBucket - minNormalizedBucket) / bucketSize) + 1;

        if(timelineLength > ApplicationProperties.MAX_OBSERVABILITY_CHART_LENGTH) {

            throw new HandlingException(

                "Chart too big, requested: " + timelineLength + ", maximum is: " + ApplicationProperties.MAX_OBSERVABILITY_CHART_LENGTH,
                Failure.CHART_TOO_BIG
            );
        }

        final long[] timeline = new long[timelineLength];
        long counter = minNormalizedBucket;

        for(int i = 0; i < timelineLength; i++) {

            timeline[i] = counter;
            counter += bucketSize;
        }

        final int allStatusesSize = allStatuses.size();
        final LineChartEntry[] rpsDatasets = new LineChartEntry[allStatusesSize];
        final LineChartEntry[] latencyDatasets = new LineChartEntry[allStatusesSize];

        int idx = 0;

        for(final String status : allStatuses) {

            rpsDatasets[idx] = new LineChartEntry(status, timelineLength);
            latencyDatasets[idx] = new LineChartEntry(status, timelineLength);

            idx++;
        }

        for(int i = 0; i < timelineLength; i++) {

            final Map<String, RequestMetricsAggregationEntity> innerMap = aggregationMap.get(timeline[i]);

            if(innerMap != null) {

                for(int j = 0; j < allStatusesSize; j++) {

                    final RequestMetricsAggregationEntity aggregation = innerMap.get(rpsDatasets[j].getLabel());

                    if(aggregation != null) {

                        final int aggregationCount = aggregation.getCount();

                        rpsDatasets[j].getData()[i] = aggregationCount;
                        latencyDatasets[j].getData()[i] = Math.ceilDiv(aggregation.getLatencySum(), aggregationCount);
                    }
                }
            }
        }

        final LineChartEntity rpsChart = new LineChartEntity(timeline, rpsDatasets);
        final LineChartEntity latencyChart = new LineChartEntity(timeline, latencyDatasets);

        return writer -> {

            writer.write("{\"rates\":");
            rpsChart.stream(writer);
            writer.write(",\"latencies\":");
            latencyChart.stream(writer);
            writer.write('}');
        };
    }

    ///..
    public ChunkedResponseBodyCallback getSystemMetrics(final HttpExchange exchange) throws HandlingException, IOException {

        final SearchFilter filter = this.validateAndExtractFilter(

            exchange,
            FilterFieldType.RANGE_START,
            FilterFieldType.RANGE_END,
            FilterFieldType.BUCKET_SIZE
        );

        final long startTimestamp = filter.getStartTime();
        final long endTimestamp = filter.getEndTime();
        final long bucketSize = filter.getBucketSize();

        final Cursor<SystemMetricsEntity> cursor = this.observabilityDatabase.readSystemMetrics(filter);
        final List<SystemMetricsEntity> systemMetrics = cursor.getAll();

        cursor.close();

        final int dynamicPropertiesLength = SystemMetricsAggregationEntity.getDynamicProbeNames().length;
        final List<Set<String>> maxDynamics = new ArrayList<>(dynamicPropertiesLength);
        final Map<Long, SystemMetricsAggregationEntity> aggregationMap = new HashMap<>();
        final int length = systemMetrics.size();

        for(int i = 0; i < dynamicPropertiesLength; i++) {

            maxDynamics.add(Set.of());
        }

        for(int i = 0; i < length; i++) {

            final SystemMetricsEntity systemMetric = systemMetrics.get(i);
            final long timestamp = systemMetric.getTimestamp();

            aggregationMap.computeIfAbsent(timestamp - (timestamp % bucketSize), _ -> new SystemMetricsAggregationEntity()).update(systemMetric, maxDynamics);
        }

        final long minNormalizedBucket = startTimestamp - (startTimestamp % bucketSize);
        final long maxNormalizedBucket = endTimestamp - (endTimestamp % bucketSize);
        final int timelineLength = (int)((maxNormalizedBucket - minNormalizedBucket) / bucketSize) + 1;

        if(timelineLength > ApplicationProperties.MAX_OBSERVABILITY_CHART_LENGTH) {

            throw new HandlingException(

                "Chart too big, requested: " + timelineLength + ", maximum is: " + ApplicationProperties.MAX_OBSERVABILITY_CHART_LENGTH,
                Failure.CHART_TOO_BIG
            );
        }

        final long[] timeline = new long[timelineLength];
        long counter = minNormalizedBucket;

        for(int i = 0; i < timelineLength; i++) {

            timeline[i] = counter;
            counter += bucketSize;
        }

        final String[] probes = SystemMetricsAggregationEntity.getProbeNames();
        final String[] dynamicProbes = SystemMetricsAggregationEntity.getDynamicProbeNames();
        final List<LineChartEntry> datasets = new ArrayList<>(probes.length << 1);

        for(final String probe : probes) {

            datasets.add(new LineChartEntry(probe, timelineLength));
        }

        for(final String storageKeys : maxDynamics.get(0)) {

            datasets.add(new LineChartEntry(dynamicProbes[0] + "(" + storageKeys + ')' , timelineLength));
        }

        for(final String interfaceKeys : maxDynamics.get(1)) {

            datasets.add(new LineChartEntry(dynamicProbes[1] + "(" + interfaceKeys + ')' , timelineLength));
        }

        for(final String interfaceKeys : maxDynamics.get(2)) {

            datasets.add(new LineChartEntry(dynamicProbes[2] + "(" + interfaceKeys + ')' , timelineLength));
        }

        final int storageUsedLength = maxDynamics.get(0).size();
        final int interfaceStatsLength = maxDynamics.get(1).size() + maxDynamics.get(2).size() + 1;

        for(int i = 0; i < timelineLength; i++) {

            final SystemMetricsAggregationEntity aggregation = aggregationMap.get(timeline[i]);
            if(aggregation != null) aggregation.updateDatasets(datasets, i, maxDynamics);
        }

        final String[] chartNames = SystemMetricsAggregationEntity.getChartKeys();
        final LineChartEntity[] charts = new LineChartEntity[chartNames.length];
        final LineChartEntry[] storageChartEntries = new LineChartEntry[storageUsedLength];
        final LineChartEntry[] socketsChartEntries = new LineChartEntry[interfaceStatsLength];

        charts[0] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(0)}); // threads
        charts[1] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(1)}); // classes
        charts[2] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(2)}); // ips
        charts[3] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(3), datasets.get(4), datasets.get(5), datasets.get(6)}); // IO
        charts[4] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(7), datasets.get(8)}); // GC
        charts[5] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(9), datasets.get(10), datasets.get(11)}); // CPU
        charts[6] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(12), datasets.get(13), datasets.get(14)}); // memory
        charts[7] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(15)}); // equilibrium
        charts[8] = new LineChartEntity(timeline, storageChartEntries); // storage
        charts[9] = new LineChartEntity(timeline, socketsChartEntries); // sockets

        final int offset = probes.length;

        for(int i = 0; i < storageUsedLength; i++) {

            storageChartEntries[i] = datasets.get(i + offset);
        }

        socketsChartEntries[0] = datasets.get(16);

        for(int i = 1; i < interfaceStatsLength; i++) {

            socketsChartEntries[i] = datasets.get(i + storageUsedLength + offset - 1);
        }

        return writer -> {

            final int limit = chartNames.length - 1;
            writer.write('{');

            for(int i = 0; i < limit; i++) {

                writer.write('\"');
                writer.write(chartNames[i]);
                writer.write("\":");
                charts[i].stream(writer);
                writer.write(',');
            }

            writer.write('\"');
            writer.write(chartNames[limit]);
            writer.write("\":");
            charts[limit].stream(writer);
            writer.write('}');
        };
    }

    ///..
    public ChunkedResponseBodyCallback getCrawlMetrics(final HttpExchange exchange) throws HandlingException, IOException {

        final SearchFilter filter = this.validateAndExtractFilter(

            exchange,
            FilterFieldType.RANGE_START,
            FilterFieldType.RANGE_END,
            FilterFieldType.STRING,
            FilterFieldType.STRING,
            FilterFieldType.STRING,
            FilterFieldType.STRING,
            FilterFieldType.STRING
        );

        final Cursor<RequestMetricsEntity> cursor = this.observabilityDatabase.readRequests(filter);
        final List<RequestMetricsEntity> requests = cursor.getAll();

        cursor.close();

        final Map<String, CrawlAggregationEntity> crawlAggregation = new HashMap<>();
        final Map<String, UserAgentAggregationEntity> userAgentAggregation = new HashMap<>();
        final Map<InetAddress, RemoteIpAddressAggregationEntity> remoteIpAddressAggregation = new HashMap<>();
        final int length = requests.size();

        for(int i = 0; i < length; i++) {

            final RequestMetricsEntity entity = requests.get(i);

            final String uri = entity.getUri();
            final String userAgent = entity.getUserAgent();
            final InetAddress remoteAddress = entity.getRemoteIpAddress();
            final long timestamp = entity.getTimestamp();

            crawlAggregation.computeIfAbsent(uri, _ -> new CrawlAggregationEntity(entity.getDomain(), uri)).update(timestamp, entity.getHttpStatus());
            userAgentAggregation.computeIfAbsent(userAgent, _ -> new UserAgentAggregationEntity(userAgent)).update(timestamp);
            remoteIpAddressAggregation.computeIfAbsent(remoteAddress, _ -> new RemoteIpAddressAggregationEntity(remoteAddress)).update(timestamp);
        }

        final List<CrawlAggregationEntity> sortedCrawls = new ArrayList<>(crawlAggregation.values());
        final List<UserAgentAggregationEntity> sortedUserAgents = new ArrayList<>(userAgentAggregation.values());
        final List<RemoteIpAddressAggregationEntity> sortedRemoteIpAddresses = new ArrayList<>(remoteIpAddressAggregation.values());

        sortedCrawls.sort((a, b) -> Integer.compare(b.getNumberOfCalls() , a.getNumberOfCalls()));
        sortedUserAgents.sort((a, b) -> Integer.compare(b.getNumberOfCalls() , a.getNumberOfCalls()));
        sortedRemoteIpAddresses.sort((a, b) -> Integer.compare(b.getNumberOfCalls() , a.getNumberOfCalls()));

        return writer -> {

            final int sortedCrawlsLength = sortedCrawls.size();
            final int sortedUserAgentsLength = sortedUserAgents.size();
            final int sortedRemoteIpAddressesLength = sortedRemoteIpAddresses.size();

            for(int i = 0; i < sortedCrawlsLength; i++) {

                sortedCrawls.get(i).stream(writer);
                writer.write('\n');
            }

            writer.write('\n');

            for(int i = 0; i < sortedUserAgentsLength; i++) {

                sortedUserAgents.get(i).stream(writer);
                writer.write('\n');
            }

            writer.write('\n');

            for(int i = 0; i < sortedRemoteIpAddressesLength; i++) {

                sortedRemoteIpAddresses.get(i).stream(writer);
                writer.write('\n');
            }
        };
    }

    ///.
    private SearchFilter validateAndExtractFilter(final HttpExchange exchange, final FilterFieldType... filterFieldTypes) throws HandlingException {

        final List<String> splits = GenericUtils.fastSplit(exchange.getRequestHeaders().get(HttpHeader.FILTER), ApplicationProperties.FIELD_SEPARATOR);
        final int length = splits.size();
        final SearchFilter searchFilter = new SearchFilter();

        if(splits.isEmpty()) throw new HandlingException("Filter header cannot be empty", Failure.MALFORMED_OR_MISSING_FILTER_HEADER);

        if(length != filterFieldTypes.length) {

            throw new HandlingException("Filter must have " + filterFieldTypes.length + " components", Failure.MALFORMED_OR_MISSING_FILTER_HEADER);
        }

        try {

            for(int i = 0; i < length; i++) {

                switch(filterFieldTypes[i]) {

                    case RANGE_START: searchFilter.setStartTime(Long.parseLong(splits.get(i))); break;
                    case RANGE_END: searchFilter.setEndTime(Long.parseLong(splits.get(i))); break;
                    case STRING: searchFilter.getStrings().add(splits.get(i)); break;
                    case EMPTY: searchFilter.getStrings().add(""); break;

                    case BUCKET_SIZE:

                        final long bucketSize = Long.parseLong(splits.get(i));

                        if(bucketSize <= 0) throw new HandlingException("Bucket size must be > 0", Failure.MALFORMED_OR_MISSING_FILTER_HEADER);
                        searchFilter.setBucketSize(bucketSize);

                    break;
                }
            }
        }

        catch(final NumberFormatException _) {

            throw new HandlingException("Number parse failure", Failure.MALFORMED_OR_MISSING_FILTER_HEADER);
        }

        if(searchFilter.getStartTime() > searchFilter.getEndTime()) {

            throw new HandlingException("Start time cannot be greater than end time", Failure.MALFORMED_OR_MISSING_FILTER_HEADER);
        }

        return searchFilter;
    }

    ///..
    private void write(final Path path, final Set<String> data) throws IOException {

        Files.createDirectories(path.getParent());
        Files.write(path, data, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    ///..
    private int applyRetention(final ObservabilityDirectory<?> observabilityFile, final LocalDateTime boundaryDate) {

        try {

            return observabilityFile.deleteAll(boundaryDate);
        }

        catch(final IOException exc) {

            this.logger.error("Could not delete old files from '" + observabilityFile.getDirectory() + "'", exc);
            return 0;
        }
    }

    ///..
    private void retentionTask(final long now, final Duration retention) {

        final long days = retention.toDays();

        final LocalDateTime boundaryDate = LocalDateTime

            .ofInstant(Instant.ofEpochMilli(now), GenericUtils.DEFAULT_ZONE_ID)
            .minusDays(days)
            .truncatedTo(ChronoUnit.HOURS)
        ;

        final int numLogFilesDeleted = this.applyRetention(this.observabilityDatabase.getLogsDirectory(), boundaryDate);
        final int numRequestMetricFilesDeleted = this.applyRetention(this.observabilityDatabase.getRequestMetricsDirectory(), boundaryDate);
        final int numSystemMetricFilesDeleted = this.applyRetention(this.observabilityDatabase.getSystemMetricsDirectory(), boundaryDate);

        if(numLogFilesDeleted > 0 || numRequestMetricFilesDeleted > 0 || numSystemMetricFilesDeleted > 0) {

            this.logger.info(

                "Deleted " + numLogFilesDeleted + " log files, " +
                numRequestMetricFilesDeleted + " request metric files, " +
                numSystemMetricFilesDeleted + " system metric files"
            );
        }
    }

    ///..
    private void createReportTask(final long now) {

        logger.info("Begin IP abuse report generation...");

        final Set<String> ipv4s = new HashSet<>();
        final Set<String> ipv6s = new HashSet<>();

        final SearchFilter searchFilter = new SearchFilter();
        searchFilter.setStrings(List.of("", "", "", "", ""));

        try {

            final Cursor<RequestMetricsEntity> cursor = this.observabilityDatabase.readRequests(searchFilter);
            final List<RequestMetricsEntity> requests = cursor.getAll();
            final int length = requests.size();

            cursor.close();

            for(int i = 0; i < length; i++) {

                final RequestMetricsEntity entity = requests.get(i);
                final InetAddress ipAddress = entity.getRemoteIpAddress();

                if(entity.isUriBad() && ipAddress != null) {

                    if(ipAddress instanceof Inet4Address) ipv4s.add(ipAddress.toString());
                    else ipv6s.add(ipAddress.toString());
                }
            }

            this.write(this.ipv4BlocklistPath, ipv4s);
            this.write(this.ipv6BlocklistPath, ipv6s);

            logger.info("End IP abuse report generation. Collected: " + ipv4s.size() + " IPv4s, " + ipv6s.size() + " IPv6s");
        }

        catch(final IOException exc) {

            this.logger.error("Could not generate IP blocklists", exc);
        }
    }

    ///
}

/*
    get logs filter:

        startTime|endTime|severity|threadPattern|loggerPattern|messagePattern|exceptionClassPattern
        reqd     |reqd   |ok or ""|ok or ""     |ok or ""     |ok or ""      |ok or ""

    get request metrics filter:

        startTime|endTime|bucketSize
        reqd     |reqd   |reqd

    get system metrics filter:

        startTime|endTime|bucketSize
        reqd     |reqd   |reqd

    get crawl metrics filter:

        startTime|endTime|isUnknown|userAgentPattern|uriPattern|domainPattern|remoteIpAddressPattern
        reqd     |reqd   | ok or ""| ok or ""       | ok or "" | ok or ""    | ok or ""
*/
