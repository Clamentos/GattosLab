package io.github.clamentos.gattoslab.observability;

///
import io.github.clamentos.gattoslab.configuration.ApplicationProperties;
import io.github.clamentos.gattoslab.datastructures.Pair;
import io.github.clamentos.gattoslab.datastructures.Siphon;
import io.github.clamentos.gattoslab.exceptions.EntityTooBigException;
import io.github.clamentos.gattoslab.observability.database.ObservabilityDatabase;
import io.github.clamentos.gattoslab.observability.database.ObservabilityDirectory;
import io.github.clamentos.gattoslab.observability.logging.Logger;
import io.github.clamentos.gattoslab.observability.logging.LoggerRoot;
import io.github.clamentos.gattoslab.observability.logging.SquashingLogger;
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
import io.github.clamentos.gattoslab.server.components.connection.ConnectionsTracker;
import io.github.clamentos.gattoslab.server.http.handling.components.ChunkedResponseBodyCallback;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpExchange;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpHeader;
import io.github.clamentos.gattoslab.server.http.handling.components.HttpStatus;
import io.github.clamentos.gattoslab.utils.GenericUtils;

///..
import java.io.Closeable;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

///
public final class ObservabilityService implements Closeable {

    ///
    private static final int SLEEP_NANOS = 100_000;

    ///.
    private final Logger logger;
    private final SquashingLogger squashingLogger;

    ///..
    private final ObservabilityDirectory<RequestMetricsEntity> requestMetricsDirectory;
    private final ObservabilityDirectory<SystemMetricsEntity> systemMetricsDirectory;

    private final Siphon<RequestMetricsEntity> primarySiphon;
    private final Siphon<RequestMetricsEntity> secondarySiphon;
    private final AtomicReference<Siphon<RequestMetricsEntity>> currentSiphonReference;

    private final SystemMetricsService systemMetricsService;
    private final ObservabilityDatabase observabilityDatabase;

    ///..
    private final Path ipv4BlocklistPath;
    private final Path ipv6BlocklistPath;

    ///
    public ObservabilityService(

        final ApplicationProperties applicationProperties,
        final SquashingLogger squashingLogger,
        final ConnectionsTracker httpConnectionsTracker,
        final BatchScheduler batchScheduler

    ) throws IOException {

        this.logger = new Logger();
        this.squashingLogger = squashingLogger;

        final Logger fileLogger = new Logger(ObservabilityDirectory.class.getSimpleName());

        this.requestMetricsDirectory = new ObservabilityDirectory<>(fileLogger, applicationProperties.getRequestMetricsFilePathTemplate());
        this.systemMetricsDirectory = new ObservabilityDirectory<>(fileLogger, applicationProperties.getSystemMetricsFilePathTemplate());

        this.primarySiphon = new Siphon<>(

            RequestMetricsEntity.class,
            ApplicationProperties.REQUEST_METRICS_SIPHON_CAPACITY,
            RequestMetricsEntity::new,
            this::drainSiphonTask
        );

        this.secondarySiphon = new Siphon<>(

            RequestMetricsEntity.class,
            ApplicationProperties.REQUEST_METRICS_SIPHON_CAPACITY,
            RequestMetricsEntity::new,
            this::drainSiphonTask
        );

        this.currentSiphonReference = new AtomicReference<>(this.primarySiphon);

        this.systemMetricsService = new SystemMetricsService(httpConnectionsTracker, batchScheduler.schedule(

            this::pollSystemMetricsTask,
            "gattos-lab-system-metrics-poll-task",
            applicationProperties.getSystemMetricsPollCron()
        ));

        this.observabilityDatabase = new ObservabilityDatabase(

            LoggerRoot.getInstance().getLogsDirectory(),
            this.requestMetricsDirectory,
            this.systemMetricsDirectory
        );

        this.ipv4BlocklistPath = applicationProperties.getIpv4BlocklistPath();
        this.ipv6BlocklistPath = applicationProperties.getIpv6BlocklistPath();

        batchScheduler.schedule(

            _ -> this.currentSiphonReference.get().drain(),
            "gattos-lab-metrics-drain-task",
            applicationProperties.getRequestMetricsDrainPoll()
        );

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

        this.requestEndedInternal(exchange, exchange.getResponseStatus());
    }

    ///..
    public void requestPartiallyEnded(final HttpExchange exchange) {

        this.requestEndedInternal(exchange, HttpStatus.TRUNCATED);
    }

    ///..
    public ChunkedResponseBodyCallback getLogs(final HttpExchange exchange) throws IOException, ParseException {

        /*
            filter:
                startTime|endTime|severity|threadPattern|loggerPattern|messagePattern|exceptionClassPattern
                reqd     |reqd   |ok or ""|ok or ""     |ok or ""     |ok or ""      |ok or ""
        */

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

        final Stream<String> logStream = this.observabilityDatabase.readLogs(filter);
        final Iterator<String> logs = logStream.iterator();

        return writer -> {

            while(logs.hasNext()) {

                writer.write(logs.next());
                writer.write('\n');
            }

            logStream.close();
        };
    }

    ///..
    public ChunkedResponseBodyCallback getRequestMetrics(final HttpExchange exchange) throws IOException, ParseException {

        /*
            filter:
                startTime|endTime|bucketSize
                reqd     |reqd   |reqd
        */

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

        final Stream<RequestMetricsEntity> requestStream = this.observabilityDatabase.readRequests(filter);
        final List<RequestMetricsEntity> requests = requestStream.toList();
        final int length = requests.size();

        requestStream.close();

        final Map<Long, Map<String, RequestMetricsAggregationEntity>> aggregationMap = new HashMap<>();
        final Set<String> allStatuses = new HashSet<>();

        for(int i = 0; i < length; i++) {

            final RequestMetricsEntity entity = requests.get(i);
            final long bucket = (entity.getTimestamp() / bucketSize) * bucketSize;
            final String status = HttpStatus.decode(entity.getHttpStatus()).toString();

            final RequestMetricsAggregationEntity aggregation = aggregationMap

                .computeIfAbsent(bucket, _ -> new HashMap<>())
                .computeIfAbsent(status, _ -> new RequestMetricsAggregationEntity())
            ;

            aggregation.setCount(aggregation.getCount() + 1);
            aggregation.setLatencySum(aggregation.getLatencySum() + entity.getLatency());
            allStatuses.add(status);
        }

        final long minNormalizedBucket = (startTimestamp / bucketSize) * bucketSize;
        final long maxNormalizedBucket = (endTimestamp / bucketSize) * bucketSize;
        final int timelineLength = (int)((maxNormalizedBucket - minNormalizedBucket) / bucketSize) + 1;

        if(timelineLength > ApplicationProperties.MAX_OBSERVABILITY_CHART_LENGTH) {

            throw new EntityTooBigException("Chart too big, requested: " + timelineLength);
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
    public ChunkedResponseBodyCallback getSystemMetrics(final HttpExchange exchange) throws IOException, ParseException {

        /*
            filter:
                startTime|endTime|bucketSize
                reqd     |reqd   |reqd
        */

        final SearchFilter filter = this.validateAndExtractFilter(

            exchange,
            FilterFieldType.RANGE_START,
            FilterFieldType.RANGE_END,
            FilterFieldType.BUCKET_SIZE
        );

        final long startTimestamp = filter.getStartTime();
        final long endTimestamp = filter.getEndTime();
        final long bucketSize = filter.getBucketSize();

        final Stream<SystemMetricsEntity> systemMetricStream = this.observabilityDatabase.readSystemMetrics(filter);
        final List<SystemMetricsEntity> systemMetrics = systemMetricStream.toList();
        final int length = systemMetrics.size();

        systemMetricStream.close();
        final Map<Long, SystemMetricsAggregationEntity> aggregationMap = new HashMap<>();

        for(int i = 0; i < length; i++) {

            final SystemMetricsEntity systemMetric = systemMetrics.get(i);
            final long bucket = (systemMetric.getTimestamp() / bucketSize) * bucketSize;

            final SystemMetricsAggregationEntity aggregation = aggregationMap.computeIfAbsent(bucket, _ -> new SystemMetricsAggregationEntity());

            aggregation.setSocketsOpened(new LinkedHashMap<>());
            aggregation.setSocketsClosed(new LinkedHashMap<>());

            aggregation.setPlatformThreads(aggregation.getPlatformThreads() + systemMetric.getPlatformThreads());
            aggregation.setClassesLoaded(aggregation.getClassesLoaded() + systemMetric.getClassesLoaded());
            aggregation.setSockets(aggregation.getSockets() + systemMetric.getSockets());
            aggregation.setConnectedIps(aggregation.getConnectedIps() + systemMetric.getConnectedIps());
            aggregation.setFileReads(aggregation.getFileReads() + systemMetric.getFileReads());
            aggregation.setFileWrites(aggregation.getFileWrites() + systemMetric.getFileWrites());
            aggregation.setSocketReads(aggregation.getSocketReads() + systemMetric.getSocketReads());
            aggregation.setSocketWrites(aggregation.getSocketWrites() + systemMetric.getSocketWrites());
            aggregation.setGcCounts(aggregation.getGcCounts() + systemMetric.getGcCounts());
            aggregation.setGcPauseMilliseconds(aggregation.getGcPauseMilliseconds() + systemMetric.getGcPauseMilliseconds());
            aggregation.setCpuLoadJvmUser(aggregation.getCpuLoadJvmUser() + systemMetric.getCpuLoadJvmUser());
            aggregation.setCpuLoadJvmSystem(aggregation.getCpuLoadJvmSystem() + systemMetric.getCpuLoadJvmSystem());
            aggregation.setCpuLoadMachineTotal(aggregation.getCpuLoadMachineTotal() + systemMetric.getCpuLoadMachineTotal());
            aggregation.setSystemMemoryUsed(aggregation.getSystemMemoryUsed() + systemMetric.getSystemMemoryUsed());
            aggregation.setMetaSpaceUsed(aggregation.getMetaSpaceUsed() + systemMetric.getMetaSpaceUsed());
            aggregation.setHeapUsed(aggregation.getHeapUsed() + systemMetric.getHeapUsed());
            aggregation.setStorageUsed(aggregation.getStorageUsed() + systemMetric.getStorageUsed());
            aggregation.setRequestMetricsEquilibrium(aggregation.getRequestMetricsEquilibrium() + systemMetric.getRequestMetricsEquilibrium());

            final Map<String, AtomicLong> socketsOpenedMap = aggregation.getSocketsOpened();
            final Map<String, AtomicLong> socketsClosedMap = aggregation.getSocketsClosed();

            for(final Pair<String, Long> socketsOpened : systemMetric.getSocketsOpened()) {

                final AtomicLong value = socketsOpenedMap.computeIfAbsent(socketsOpened.getA(), _ -> new AtomicLong());
                value.set(Math.max(value.get(), socketsOpened.getB()));
            }

            for(final Pair<String, Long> socketsClosed : systemMetric.getSocketsClosed()) {

                final AtomicLong value = socketsClosedMap.computeIfAbsent(socketsClosed.getA(), _ -> new AtomicLong());
                value.set(Math.max(value.get(), socketsClosed.getB()));
            }

            aggregation.setCount(aggregation.getCount() + 1);
        }

        final long minNormalizedBucket = (startTimestamp / bucketSize) * bucketSize;
        final long maxNormalizedBucket = (endTimestamp / bucketSize) * bucketSize;
        final int timelineLength = (int)((maxNormalizedBucket - minNormalizedBucket) / bucketSize) + 1;

        if(timelineLength > ApplicationProperties.MAX_OBSERVABILITY_CHART_LENGTH) {

            throw new EntityTooBigException("Chart too big, requested: " + timelineLength);
        }

        final long[] timeline = new long[timelineLength];
        long counter = minNormalizedBucket;

        for(int i = 0; i < timelineLength; i++) {

            timeline[i] = counter;
            counter += bucketSize;
        }

        final String[] probes = SystemMetricsAggregationEntity.getProbeNames();
        final List<LineChartEntry> datasets = new ArrayList<>(probes.length << 1);

        for(final String probe : probes) {

            datasets.add(new LineChartEntry(probe, timelineLength));
        }

        for(final Pair<String, Long> interfaceStats : systemMetrics.get(0).getSocketsOpened()) {

            datasets.add(new LineChartEntry("Sockets opened (" + interfaceStats.getA() + ')' , timelineLength));
        }

        for(final Pair<String, Long> interfaceStats : systemMetrics.get(0).getSocketsClosed()) {

            datasets.add(new LineChartEntry("Sockets closed (" + interfaceStats.getA() + ')' , timelineLength));
        }

        for(int i = 0; i < timelineLength; i++) {

            final SystemMetricsAggregationEntity aggregation = aggregationMap.get(timeline[i]);

            if(aggregation != null) {

                final long count = aggregation.getCount();

                datasets.get(0).getData()[i] = Math.ceilDiv(aggregation.getPlatformThreads(), count);
                datasets.get(1).getData()[i] = Math.ceilDiv(aggregation.getClassesLoaded(), count);
                datasets.get(2).getData()[i] = Math.ceilDiv(aggregation.getConnectedIps(), count);
                datasets.get(3).getData()[i] = aggregation.getFileReads();
                datasets.get(4).getData()[i] = aggregation.getFileWrites();
                datasets.get(5).getData()[i] = aggregation.getSocketReads();
                datasets.get(6).getData()[i] = aggregation.getSocketWrites();
                datasets.get(7).getData()[i] = aggregation.getGcCounts();
                datasets.get(8).getData()[i] = aggregation.getGcPauseMilliseconds();
                datasets.get(9).getData()[i] = Math.ceilDiv(aggregation.getCpuLoadJvmUser(), count);
                datasets.get(10).getData()[i] = Math.ceilDiv(aggregation.getCpuLoadJvmSystem(), count);
                datasets.get(11).getData()[i] = Math.ceilDiv(aggregation.getCpuLoadMachineTotal(), count);
                datasets.get(12).getData()[i] = Math.ceilDiv(aggregation.getSystemMemoryUsed(), count);
                datasets.get(13).getData()[i] = Math.ceilDiv(aggregation.getMetaSpaceUsed(), count);
                datasets.get(14).getData()[i] = Math.ceilDiv(aggregation.getHeapUsed(), count);
                datasets.get(15).getData()[i] = Math.ceilDiv(aggregation.getStorageUsed(), count);
                datasets.get(16).getData()[i] = aggregation.getRequestMetricsEquilibrium();
                datasets.get(17).getData()[i] = Math.ceilDiv(aggregation.getSockets(), count);

                int j = 18;

                for(final Entry<String, AtomicLong> socketsOpened : aggregation.getSocketsOpened().entrySet()) {

                    datasets.get(j++).getData()[i] = Math.ceilDiv(socketsOpened.getValue().get(), count);
                }

                for(final Entry<String, AtomicLong> socketsClosed : aggregation.getSocketsClosed().entrySet()) {

                    datasets.get(j++).getData()[i] = Math.ceilDiv(socketsClosed.getValue().get(), count);
                }
            }
        }

        final String[] chartNames = SystemMetricsAggregationEntity.getChartKeys();
        final LineChartEntity[] charts = new LineChartEntity[chartNames.length];

        final int socketsChartEntriesSize = datasets.size() - 17;
        final LineChartEntry[] socketsChartEntries = new LineChartEntry[socketsChartEntriesSize];

        charts[0] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(0)});
        charts[1] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(1)});
        charts[2] = new LineChartEntity(timeline, socketsChartEntries);
        charts[3] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(2)});
        charts[4] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(3), datasets.get(4), datasets.get(5), datasets.get(6)});
        charts[5] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(7), datasets.get(8)});
        charts[6] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(9), datasets.get(10), datasets.get(11)});
        charts[7] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(12), datasets.get(13), datasets.get(14)});
        charts[8] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(15)});
        charts[9] = new LineChartEntity(timeline, new LineChartEntry[]{datasets.get(16)});

        socketsChartEntries[0] = datasets.get(17);

        for(int i = 1; i < socketsChartEntriesSize; i++) {

            socketsChartEntries[i] = datasets.get(i + 17);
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
    public ChunkedResponseBodyCallback getCrawlMetrics(final HttpExchange exchange) throws IOException, ParseException {

        /*
            filter:
                startTime|endTime|isUnknown|userAgentPattern|uriPattern|domainPattern|remoteIpAddressPattern
                reqd     |reqd   | ok or ""| ok or ""       | ok or "" | ok or ""    | ok or ""
        */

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

        final Stream<RequestMetricsEntity> requestStream = this.observabilityDatabase.readRequests(filter);
        final List<RequestMetricsEntity> requests = requestStream.toList();
        final int length = requests.size();

        requestStream.close();

        final Map<String, CrawlAggregationEntity> crawlAggregation = new HashMap<>();
        final Map<String, UserAgentAggregationEntity> userAgentAggregation = new HashMap<>();
        final Map<InetAddress, RemoteIpAddressAggregationEntity> remoteIpAddressAggregation = new HashMap<>();

        for(int i = 0; i < length; i++) {

            final RequestMetricsEntity entity = requests.get(i);

            final String uri = entity.getUri();
            final String userAgent = entity.getUserAgent();
            final InetAddress remoteAddress = entity.getRemoteIpAddress();
            final long timestamp = entity.getTimestamp();

            final CrawlAggregationEntity crawl = crawlAggregation.computeIfAbsent(uri, _ -> new CrawlAggregationEntity(entity.getDomain(), uri));

            if(timestamp > crawl.getLastCalled()) crawl.setLastCalled(timestamp);
            crawl.setNumberOfCalls(crawl.getNumberOfCalls() + 1);
            crawl.getStatuses().add(entity.getHttpStatus());

            final UserAgentAggregationEntity agent = userAgentAggregation.computeIfAbsent(userAgent, _ -> new UserAgentAggregationEntity(userAgent));

            if(timestamp > agent.getLastSeen()) agent.setLastSeen(timestamp);
            agent.setNumberOfCalls(agent.getNumberOfCalls() + 1);

            final RemoteIpAddressAggregationEntity address = remoteIpAddressAggregation.computeIfAbsent(

                remoteAddress,
                _ -> new RemoteIpAddressAggregationEntity(remoteAddress)
            );

            if(timestamp > address.getLastSeen()) address.setLastSeen(timestamp);
            address.setNumberOfCalls(address.getNumberOfCalls() + 1);
        }

        final List<CrawlAggregationEntity> sortedCrawls = new ArrayList<>(crawlAggregation.values());
        final List<UserAgentAggregationEntity> sortedUserAgents = new ArrayList<>(userAgentAggregation.values());
        final List<RemoteIpAddressAggregationEntity> sortedRemoteIpAddresses = new ArrayList<>(remoteIpAddressAggregation.values());

        sortedCrawls.sort((a, b) -> b.getNumberOfCalls() - a.getNumberOfCalls());
        sortedUserAgents.sort((a, b) -> b.getNumberOfCalls() - a.getNumberOfCalls());
        sortedRemoteIpAddresses.sort((a, b) -> b.getNumberOfCalls() - a.getNumberOfCalls());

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

    ///..
    @Override
    public void close() {

        this.logger.info("Begin shutdown...");

        this.currentSiphonReference.get().drain();
        this.systemMetricsService.close();

        this.logger.info("End shutdown");
    }

    ///.
    private void requestEndedInternal(final HttpExchange exchange, final HttpStatus status) {

        if(exchange.isTracked()) return;

        if(exchange.getResponseStatus() != HttpStatus.TOO_MANY_REQUESTS) {

            int attempts = ApplicationProperties.MAX_OBSERVABILITY_POLL_ATTEMPTS;

            while(attempts > 0 && !(this.currentSiphonReference.get().update(entity -> this.updateRequestMetrics(entity, exchange, status)))) {

                GenericUtils.silentSleepNanos(SLEEP_NANOS);
                attempts--;
            }

            if(attempts == 0) this.squashingLogger.warning(GenericUtils.composeMessageForSquash("requestEndedInternal time out"));
        }

        this.systemMetricsService.requestMetricCreated();
        exchange.setTracked(true);
    }

    ///..
    private void updateRequestMetrics(final RequestMetricsEntity requestMetricsEntity, final HttpExchange exchange, final HttpStatus status) {

        final long startTime = exchange.getStartTime();

        requestMetricsEntity.setTimestamp(startTime);
        requestMetricsEntity.setLatency((int)(exchange.getEndTime() - startTime));
        requestMetricsEntity.setDomain(exchange.getDomain());
        requestMetricsEntity.setUri(exchange.getUri());
        requestMetricsEntity.setUserAgent(exchange.getRequestHeaders().get(HttpHeader.USER_AGENT));
        requestMetricsEntity.setUnknown(exchange.getResource() == null);
        requestMetricsEntity.setHttpStatus((short)status.getCode());
        requestMetricsEntity.setUriBad(exchange.isUriBad());
        requestMetricsEntity.setRemoteIpAddress(exchange.getClientRemoteAddress());
    }

    ///..
    private SearchFilter validateAndExtractFilter(final HttpExchange exchange, final FilterFieldType... filterFieldTypes) throws ParseException {

        final List<String> splits = GenericUtils.fastSplit(

            exchange.getRequestHeaders().get(HttpHeader.FILTER),
            ApplicationProperties.FIELD_SEPARATOR
        );

        final int length = splits.size();
        final SearchFilter searchFilter = new SearchFilter();

        if(splits.isEmpty()) throw new ParseException("Header 'Filter' must be provided", -1);
        if(length != filterFieldTypes.length) throw new ParseException("'Filter' must have " + filterFieldTypes.length + " components", -1);

        try {

            for(int i = 0; i < length; i++) {

                switch(filterFieldTypes[i]) {

                    case RANGE_START: searchFilter.setStartTime(Long.parseLong(splits.get(i))); break;
                    case RANGE_END: searchFilter.setEndTime(Long.parseLong(splits.get(i))); break;
                    case STRING: searchFilter.getStrings().add(splits.get(i)); break;
                    case EMPTY: searchFilter.getStrings().add(""); break;

                    case BUCKET_SIZE:

                        final long bucketSize = Long.parseLong(splits.get(i));

                        if(bucketSize <= 0) throw new ParseException("Filter field 'bucketSize' must be > 0", -1);
                        searchFilter.setBucketSize(bucketSize);

                    break;
                }
            }
        }

        catch(final NumberFormatException exc) {

            throw new ParseException("Wrapped " + exc.getMessage(), -1);
        }

        if(searchFilter.getStartTime() > searchFilter.getEndTime()) throw new ParseException("'startTime' cannot be greater than 'endTime'", -1);
        return searchFilter;
    }

    ///..
    private void drainSiphonTask(final List<RequestMetricsEntity> requestMetrics) {

        if(!requestMetrics.isEmpty()) {

            final Siphon<RequestMetricsEntity> previousSiphon;
            if(this.currentSiphonReference.compareAndSet(this.primarySiphon, this.secondarySiphon)) previousSiphon = this.primarySiphon;

            else {

                this.currentSiphonReference.set(this.primarySiphon);
                previousSiphon = this.secondarySiphon;
            }

            while(previousSiphon.isUpdating()) {

                GenericUtils.silentSleepNanos(100_000);
            }

            try {

                this.requestMetricsDirectory.write(requestMetrics, false);
            }

            catch(final IOException exc) {

                this.logger.error("Could not write to request metrics file", exc);
            }
        }
    }

    ///..
    private void pollSystemMetricsTask(final long now) {

        if(this.systemMetricsService != null) {

            final SystemMetricsEntity systemMetric = this.systemMetricsService.sample(now);

            if(systemMetric != null) {

                try {

                    this.systemMetricsDirectory.write(List.of(systemMetric), false);
                }

                catch(final IOException exc) {

                    this.logger.error("Could not write to system metrics file", exc);
                }
            }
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

        final int numLogFilesDeleted = this.applyRetention(LoggerRoot.getInstance().getLogsDirectory(), boundaryDate);
        final int numRequestMetricFilesDeleted = this.applyRetention(requestMetricsDirectory, boundaryDate);
        final int numSystemMetricFilesDeleted = this.applyRetention(systemMetricsDirectory, boundaryDate);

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

            final Stream<RequestMetricsEntity> requestStream = this.observabilityDatabase.readRequests(searchFilter);
            final List<RequestMetricsEntity> requests = requestStream.toList();
            final int length = requests.size();

            requestStream.close();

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
    private void write(final Path path, final Set<String> data) throws IOException {

        Files.createDirectories(path.getParent());
        Files.write(path, data, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    ///
}
