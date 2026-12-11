package com.lynra.kafkatower.content;

import com.lynra.kafkatower.content.TopicSizeProbe.Tier;
import com.lynra.kafkatower.content.TopicSizeProbe.TopicSize;
import com.lynra.kafkatower.kafka.KafkaAdminConfig;
import com.lynra.kafkatower.kafka.KafkaAdminConfig.KafkaClustersProperties;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.Uuid;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Reads record content straight from a topic with a short-lived, group-less consumer (manual
 * assignment, nothing committed) and streams matches to a sink as they're found.
 *
 * <p>A search is either a direct read at an offset or a newest-first scan. A scan is served from
 * the {@link ChunkCache} where it can be, so changing a filter does not read Kafka again. The size
 * of the topic decides how: a small topic is loaded into the cache first, a medium one is scanned
 * as is, and a large one is not read at all until the search is narrowed by partition or time.
 */
@Service
public class ContentSearchService {

    private static final Duration METADATA_TIMEOUT = Duration.ofSeconds(10);
    private static final String CONSUMER_CLIENT_ID = "kafkatower-content";
    private static final String ISOLATION_READ_COMMITTED = "read_committed";

    private final Function<String, Consumer<byte[], byte[]>> consumerFactory;
    private final ChunkCache cache;
    private final TopicCatalog catalog;
    private final TopicSizeProbe sizeProbe;
    private final ContentSearchSettingsService settings;
    private final TimestampSampler timestampSampler;

    @Autowired
    public ContentSearchService(KafkaClustersProperties clusters, ChunkCache cache, TopicCatalog catalog,
                                TopicSizeProbe sizeProbe, ContentSearchSettingsService settings,
                                TimestampSampler timestampSampler) {
        this(cluster -> newConsumer(clusters, cluster), cache, catalog, sizeProbe, settings, timestampSampler);
    }

    ContentSearchService(Function<String, Consumer<byte[], byte[]>> consumerFactory, ChunkCache cache,
                         TopicCatalog catalog, TopicSizeProbe sizeProbe, ContentSearchSettingsService settings,
                         TimestampSampler timestampSampler) {
        this.consumerFactory = consumerFactory;
        this.cache = cache;
        this.catalog = catalog;
        this.sizeProbe = sizeProbe;
        this.settings = settings;
        this.timestampSampler = timestampSampler;
    }

    private static Consumer<byte[], byte[]> newConsumer(KafkaClustersProperties clusters, String cluster) {
        KafkaClustersProperties.ClusterConfig cfg = clusters.getClusters().get(cluster);
        if (cfg == null) {
            throw new IllegalArgumentException("Unknown cluster: " + cluster);
        }
        Map<String, Object> props = new HashMap<>(KafkaAdminConfig.clientConfig(cfg));
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class);
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, ISOLATION_READ_COMMITTED);
        props.put(ConsumerConfig.CLIENT_ID_CONFIG, CONSUMER_CLIENT_ID);
        return new KafkaConsumer<>(props);
    }

    public void search(ContentSearchRequest req, RecordMatcher matcher,
                       java.util.function.Consumer<SearchEvent> sink, BooleanSupplier cancelled) {
        SearchBudget budget = new SearchBudget(req, cancelled);
        try (Consumer<byte[], byte[]> consumer = consumerFactory.apply(req.clusterName())) {
            List<TopicPartition> partitions = partitions(consumer, req);
            if (req.offset() == null) {
                scan(consumer, partitions, req, matcher, budget, sink);
            } else if (req.partition() == null) {
                throw new IllegalArgumentException("An offset needs a partition");
            } else {
                new DirectRead(consumer, matcher, budget, sink).read(partitions.get(0), req.offset());
            }
        }
    }

    private static List<TopicPartition> partitions(Consumer<byte[], byte[]> consumer, ContentSearchRequest req) {
        List<PartitionInfo> infos = consumer.partitionsFor(req.topic(), METADATA_TIMEOUT);
        if (infos == null || infos.isEmpty()) {
            throw new IllegalArgumentException("Unknown topic: " + req.topic());
        }
        List<TopicPartition> partitions = infos.stream()
                .filter(info -> req.partition() == null || info.partition() == req.partition())
                .map(info -> new TopicPartition(info.topic(), info.partition()))
                .toList();
        if (partitions.isEmpty()) {
            throw new IllegalArgumentException("Topic " + req.topic() + " has no partition " + req.partition());
        }
        return partitions;
    }

    private void scan(Consumer<byte[], byte[]> consumer, List<TopicPartition> partitions, ContentSearchRequest req,
                      RecordMatcher matcher, SearchBudget budget, java.util.function.Consumer<SearchEvent> sink) {
        Map<TopicPartition, Long> begin = consumer.beginningOffsets(partitions);
        Map<TopicPartition, Long> end = consumer.endOffsets(partitions);
        TopicSize size = sizeProbe.probe(req.clusterName(), req.topic(), begin, end, settings.current());
        boolean narrowed = req.partition() != null || req.hasTimeRange();
        if (size.tier() == Tier.LARGE && !narrowed) {
            sink.accept(RefinementAdvisor.advise(req.topic(), size, timestampSampler.sample(consumer, begin, end)));
            return;
        }
        List<ScanWindow> windows = req.hasTimeRange()
                ? ScanWindow.between(consumer, begin, end, req.from(), req.to())
                : ScanWindow.whole(begin, end);

        KafkaChunkReader kafkaReader = new KafkaChunkReader(consumer, budget::stopped);
        Optional<Uuid> topicId = catalog.topicId(req.clusterName(), req.topic());
        ChunkReader reader = topicId.<ChunkReader>map(id -> new CachingChunkReader(kafkaReader, cache, req.clusterName(), id))
                .orElse(kafkaReader);
        ScanEngine engine = new ScanEngine(reader, matcher, budget, sink);
        if (size.tier() == Tier.SMALL && topicId.isPresent()) {
            engine.preload(windows);
        }
        engine.scan(windows);
    }
}
