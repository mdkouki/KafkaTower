package com.lynra.kafkatower;

import com.lynra.kafkatower.agents.specialists.config.PromQlClient;
import com.lynra.kafkatower.agents.specialists.config.PromQlQueryTools;
import com.lynra.kafkatower.offload.CollectionReferenceExpander;
import com.lynra.kafkatower.offload.ListPresenter;
import com.lynra.kafkatower.offload.ToolResultLimiter;
import com.lynra.kafkatower.offload.bulk.BulkCollectionTools;
import com.lynra.kafkatower.offload.collections.CollectionReference;
import com.lynra.kafkatower.offload.collections.CollectionStore;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.collections.OffloadedCollection;
import com.lynra.kafkatower.offload.collections.StoreStats;
import com.lynra.kafkatower.tools.KafkaAdminClientTools;
import com.lynra.kafkatower.tools.OpenSearchQueryTools;
import com.lynra.kafkatower.tools.RegistryQueryTools;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Hammers the real tool layer and the offload module from many threads against live services, to see
 * how they behave under load. It needs a running Kafka cluster, a Prometheus-compatible store and the
 * KafkaTower settings that go with them (a copy of the database, with {@code DB_URL} and
 * {@code KAFKATOWER_ENCRYPTION_KEY} in the environment), so it only runs under the {@code live-load}
 * Maven profile. OpenSearch is added when {@code offload.live.os.url} is given.
 * <p>
 * Settings, all system properties: {@code offload.live.seconds} (30), {@code offload.live.threads} (32),
 * {@code offload.live.cluster} (kafka-nonprod), {@code offload.live.topic} (orders.events),
 * {@code offload.live.metrics.url} (http://localhost:8428), {@code offload.live.os.url} and
 * {@code offload.live.os.index} (app-logs-kafka). Optional store limits: {@code agent.collections.ttl-seconds}
 * and {@code agent.collections.max-bytes}.
 */
@EnabledIfSystemProperty(named = "offload.live.load", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "embabel.agent.platform.observability.enabled=false")
class OffloadLiveLoadTest {

    private static final String CLUSTER = System.getProperty("offload.live.cluster", "kafka-nonprod");
    private static final String TOPIC = System.getProperty("offload.live.topic", "orders.events");
    private static final String METRICS_URL = System.getProperty("offload.live.metrics.url", "http://localhost:8428");
    private static final String OS_URL = System.getProperty("offload.live.os.url");
    private static final String OS_INDEX = System.getProperty("offload.live.os.index", "app-logs-kafka");
    private static final String[] BULK_OPERATIONS = {"count", "slice", "all", "filter", "exclude", "group_by", "sort",
            "distinct", "chunk", "map", "flat_map"};
    private static final String EXPIRED_KEY_MESSAGE = "unknown or has expired";
    private static final String OPENSEARCH_QUERY = "{\"size\":150,\"query\":{\"match_all\":{}}}";

    @DynamicPropertySource
    static void openSearch(DynamicPropertyRegistry registry) {
        if (OS_URL == null) {
            return;
        }
        registry.add("agent.mcp.os.enabled", () -> "true");
        registry.add("agent.mcp.os.clusters." + CLUSTER + ".url", () -> OS_URL);
        registry.add("agent.mcp.os.clusters." + CLUSTER + ".index", () -> OS_INDEX);
    }

    @Autowired KafkaAdminClientTools kafka;
    @Autowired RegistryQueryTools registry;
    @Autowired(required = false) OpenSearchQueryTools openSearch;
    @Autowired BulkCollectionTools bulk;
    @Autowired OffloadRecorder recorder;
    @Autowired CollectionStore store;
    @Autowired ListPresenter presenter;
    @Autowired CollectionReferenceExpander expander;

    private final Map<String, ConcurrentLinkedQueue<Long>> latenciesMs = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> counters = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<String> problems = new ConcurrentLinkedQueue<>();
    private PromQlQueryTools promQl;

    private void count(String name) {
        counters.computeIfAbsent(name, key -> new LongAdder()).increment();
    }

    private void problem(String message) {
        if (problems.size() < 20) {
            problems.add(message);
        }
    }

    private OffloadRecorder.Captured<String> timed(String scenario, Supplier<String> call) {
        long start = System.nanoTime();
        OffloadRecorder.Captured<String> captured = recorder.capture(call);
        latenciesMs.computeIfAbsent(scenario, key -> new ConcurrentLinkedQueue<>())
                .add(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        check(scenario, captured);
        return captured;
    }

    private void check(String scenario, OffloadRecorder.Captured<String> captured) {
        String text = captured.result();
        count("calls");
        if (text.startsWith("Error")) {
            count(text.contains(EXPIRED_KEY_MESSAGE) ? "expired-or-evicted-key" : "tool-error");
            if (!text.contains(EXPIRED_KEY_MESSAGE) && !scenario.equals("bulk.all") && !scenario.equals("bulk.slice")) {
                problem(scenario + " returned " + text.substring(0, Math.min(120, text.length())));
            }
        }
        for (OffloadedCollection offloaded : captured.recording().offloaded()) {
            count("offloaded-collections");
            if (!text.contains(offloaded.key().value())) {
                problem(scenario + " recorded a key its result does not show: " + offloaded);
            }
        }
        if (scenario.startsWith("bulk") && text.length() > ToolResultLimiter.MAX_CHARS) {
            problem(scenario + " exceeded the tool result cap: " + text.length());
        }
    }

    private void chain(OffloadRecorder.Captured<String> listing) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (OffloadedCollection collection : listing.recording().offloaded()) {
            String key = collection.key().value();
            for (int step = 1 + random.nextInt(4); step > 0; step--) {
                String operation = BULK_OPERATIONS[random.nextInt(BULK_OPERATIONS.length)];
                String expression = switch (operation) {
                    case "filter", "exclude" -> "(?i)[a-m]";
                    case "group_by" -> "^([A-Za-z]+)";
                    case "map" -> "^(\\S{1,12}).*$";
                    case "flat_map" -> "[,.\\s]+";
                    case "chunk" -> "25";
                    case "slice" -> "0";
                    default -> "";
                };
                String parameter = operation.equals("map") ? "$1" : operation.equals("slice") ? String.valueOf(1 + random.nextInt(40)) : "";
                String current = key;
                OffloadRecorder.Captured<String> result = timed("bulk." + operation,
                        () -> bulk.bulkOperation(current, operation, expression, parameter));
                if (!result.result().startsWith("Error") && !result.recording().opened().contains(
                        com.lynra.kafkatower.offload.collections.CollectionKey.parse(current).orElseThrow())) {
                    problem("bulk." + operation + " did not record the key it opened");
                }
                if (result.recording().offloaded().isEmpty()) {
                    break;
                }
                key = result.recording().offloaded().get(random.nextInt(result.recording().offloaded().size())).key().value();
            }
        }
    }

    private void scenario(int pick) {
        switch (pick) {
            case 0 -> chain(timed("kafka.listTopics", () -> kafka.listTopics(CLUSTER, ".*")));
            case 1 -> chain(timed("kafka.listConsumerGroups", () -> kafka.listConsumerGroups(CLUSTER, ".*")));
            case 2 -> chain(timed("kafka.describeTopic", () -> kafka.describeTopic(CLUSTER, TOPIC)));
            case 3 -> chain(timed("registry.findTopics", () -> registry.findTopics(CLUSTER, ".*")));
            case 4 -> chain(timed("registry.findPrincipals", () -> registry.findPrincipals(CLUSTER, "")));
            case 5 -> chain(timed("promql.metrics", () -> promQl.metrics("")));
            case 6 -> chain(timed("promql.labels", () -> promQl.labels("")));
            case 7 -> {
                if (openSearch != null) {
                    chain(timed("opensearch.search", () -> openSearch.searchDocuments(CLUSTER, "", OPENSEARCH_QUERY)));
                }
            }
            default -> expandMarker();
        }
    }

    private void expandMarker() {
        OffloadRecorder.Captured<String> listing = timed("expander.setup", () -> kafka.listTopics(CLUSTER, ".*"));
        if (listing.recording().offloaded().isEmpty()) {
            return;
        }
        String expanded = expander.expand(CollectionReference.markerFor(listing.recording().offloaded().get(0).key()));
        if (expanded.contains("[[collection:")) {
            problem("a marker was left unexpanded");
        }
        count("expansions");
    }

    @Test
    void theToolLayerAndTheOffloadModuleHoldUpUnderLiveLoad() throws Exception {
        int seconds = Integer.getInteger("offload.live.seconds", 30);
        int threads = Integer.getInteger("offload.live.threads", 32);
        promQl = new PromQlQueryTools(new PromQlClient(METRICS_URL, "", "", "", ""), presenter);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        ConcurrentLinkedQueue<Long> heapMb = new ConcurrentLinkedQueue<>();
        Thread heapSampler = Thread.ofPlatform().daemon().start(() -> sampleHeap(heapMb, deadline));

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> workers = new ArrayList<>();
            for (int worker = 0; worker < threads; worker++) {
                workers.add(pool.submit(() -> {
                    while (System.nanoTime() < deadline) {
                        scenario(ThreadLocalRandom.current().nextInt(9));
                    }
                }));
            }
            for (Future<?> worker : workers) {
                worker.get();
            }
        }
        heapSampler.interrupt();
        report(seconds, threads, heapMb);

        assertThat(problems).isEmpty();
        assertThat(recorder.finishCall().offloaded()).isEmpty();
    }

    private static void sampleHeap(ConcurrentLinkedQueue<Long> heapMb, long deadlineNanos) {
        while (System.nanoTime() < deadlineNanos) {
            Runtime runtime = Runtime.getRuntime();
            heapMb.add((runtime.totalMemory() - runtime.freeMemory()) / 1_048_576);
            try {
                Thread.sleep(2_000);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void report(int seconds, int threads, ConcurrentLinkedQueue<Long> heapMb) {
        StringBuilder out = new StringBuilder("\n===== OFFLOAD LIVE LOAD =====\n");
        out.append("duration=").append(seconds).append("s threads=").append(threads).append('\n');
        out.append(String.format("%-28s %8s %8s %8s %8s %8s%n", "scenario", "count", "p50ms", "p95ms", "p99ms", "maxms"));
        new TreeMap<>(latenciesMs).forEach((name, queue) -> {
            List<Long> sorted = new ArrayList<>(queue);
            Collections.sort(sorted);
            out.append(String.format("%-28s %8d %8d %8d %8d %8d%n", name, sorted.size(), percentile(sorted, .50),
                    percentile(sorted, .95), percentile(sorted, .99), sorted.get(sorted.size() - 1)));
        });
        new TreeMap<>(counters).forEach((name, value) -> out.append("  ").append(name).append('=').append(value.sum()).append('\n'));
        StoreStats stats = store.stats();
        out.append("store: collections=").append(stats.collections()).append(" estimatedBytes=").append(stats.estimatedBytes())
                .append(" evictedForSize=").append(stats.evictedForSize()).append(" expired=").append(stats.expired()).append('\n');
        out.append("opensearch scenario ").append(openSearch == null ? "skipped (no offload.live.os.url)" : "ran").append('\n');
        if (!heapMb.isEmpty()) {
            out.append("heap used MB: min=").append(Collections.min(heapMb)).append(" max=").append(Collections.max(heapMb)).append('\n');
        }
        problems.forEach(problem -> out.append("PROBLEM ").append(problem).append('\n'));
        System.out.println(out);
    }

    private static long percentile(List<Long> sorted, double fraction) {
        return sorted.get(Math.min(sorted.size() - 1, (int) Math.floor(fraction * sorted.size())));
    }
}
