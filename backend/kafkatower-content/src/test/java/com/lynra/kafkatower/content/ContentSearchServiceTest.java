package com.lynra.kafkatower.content;

import com.lynra.kafkatower.config.AdminSettingsStore;
import com.lynra.kafkatower.content.ContentSearchRequest.HeaderFilter;
import com.lynra.kafkatower.content.ContentSearchRequest.Op;
import com.lynra.kafkatower.content.ContentSearchRequest.TextFilter;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.Uuid;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ContentSearchServiceTest {

    private static final String TOPIC = "orders";
    private static final String CLUSTER = "c";
    private final TopicPartition tp = new TopicPartition(TOPIC, 0);
    private final ChunkCache cache = new ChunkCache();
    private final TopicCatalog catalog = mock(TopicCatalog.class);
    private final AdminSettingsStore settingsStore = mock(AdminSettingsStore.class);
    private final TimestampSampler sampler = new TimestampSampler(Duration.ofMillis(30));
    private MockConsumer<byte[], byte[]> consumer;
    private ContentSearchService service;
    private final List<SearchEvent> events = new ArrayList<>();

    private static byte[] b(String s) {
        return s == null ? null : s.getBytes(StandardCharsets.UTF_8);
    }

    private static TextFilter text(Op op, String text) {
        return new TextFilter(op, text, null);
    }

    @BeforeEach
    void setUp() {
        consumer = new MockConsumer<>("earliest");
        consumer.updatePartitions(TOPIC, List.of(new PartitionInfo(TOPIC, 0, Node.noNode(), new Node[0], new Node[0])));
        consumer.assign(List.of(tp)); // MockConsumer only accepts records for assigned partitions
        consumer.updateBeginningOffsets(Map.of(tp, 0L));
        consumer.updateEndOffsets(Map.of(tp, 10L));
        for (int i = 0; i < 10; i++) {
            ConsumerRecord<byte[], byte[]> r = new ConsumerRecord<>(TOPIC, 0, i, b("k" + i), b("{\"n\":" + i + "}"));
            if (i == 3) r.headers().add(new RecordHeader("trace", b("abc")));
            consumer.addRecord(r);
        }
        consumer.addRecord(new ConsumerRecord<>(TOPIC, 0, 10, b("tomb"), null));
        consumer.updateEndOffsets(Map.of(tp, 11L));
        service = serviceOver(cluster -> consumer, ContentSearchSettings.DEFAULTS);
    }

    private ContentSearchService serviceOver(Function<String, org.apache.kafka.clients.consumer.Consumer<byte[], byte[]>> consumers,
                                             ContentSearchSettings settings) {
        when(settingsStore.read(ContentSearchSettings.SECTION, ContentSearchSettings.class)).thenReturn(Optional.of(settings));
        return new ContentSearchService(consumers, cache, catalog, new TopicSizeProbe(catalog),
                new ContentSearchSettingsService(settingsStore, cache), sampler);
    }

    private ContentSearchRequest req(TextFilter key, HeaderFilter header, TextFilter value, Integer partition, Long offset, Integer max) {
        return new ContentSearchRequest(CLUSTER, TOPIC, ContentFormat.JSON, partition, offset, null, null, null, key, header, value, max, null);
    }

    private void run(ContentSearchRequest r) {
        run(service, r, () -> false);
    }

    private void run(ContentSearchService target, ContentSearchRequest r, java.util.function.BooleanSupplier cancelled) {
        target.search(r, RecordMatcher.create(r, PayloadDecoder.create(ContentFormat.JSON, null)), events::add, cancelled);
    }

    private List<ContentRecord> records() {
        return events.stream().filter(e -> e.type().equals("records")).flatMap(e -> e.records().stream()).toList();
    }

    private SearchEvent done() {
        return events.get(events.size() - 1);
    }

    @Test
    void valueContainsFindsMatchAndStreamsProgress() {
        run(req(null, null, text(Op.CONTAINS, "\"n\":7"), null, null, null));

        assertEquals(List.of(7L), records().stream().map(ContentRecord::offset).toList());
        assertEquals("{\"n\":7}", records().get(0).value());
        assertTrue(events.stream().anyMatch(e -> e.type().equals("progress")));
        assertEquals("done", done().type());
        assertEquals(11, done().scanned());
    }

    @Test
    void scanReturnsNewestFirstAndStopsAtResultLimit() {
        run(req(text(Op.CONTAINS, "k"), null, null, null, null, 3));

        assertEquals(List.of(9L, 8L, 7L), records().stream().map(ContentRecord::offset).toList());
        assertEquals("Result limit (3) reached", done().message());
    }

    @Test
    void keyEqualsMatchesExactKeyOnly() {
        run(req(text(Op.EQUALS, "k4"), null, null, null, null, null));
        assertEquals(List.of(4L), records().stream().map(ContentRecord::offset).toList());
    }

    @Test
    void matchingIgnoresCaseUnlessAskedTo() {
        run(req(text(Op.EQUALS, "K4"), null, null, null, null, null));
        assertEquals(List.of(4L), records().stream().map(ContentRecord::offset).toList());
    }

    @Test
    void caseSensitiveMatchingCanBeRequested() {
        run(req(new TextFilter(Op.EQUALS, "K4", true), null, null, null, null, null));
        assertTrue(records().isEmpty());
    }

    @Test
    void regexFilterMatchesTheDecodedValue() {
        run(req(null, null, text(Op.REGEX, "\"n\":[89]\\b"), null, null, null));
        assertEquals(List.of(9L, 8L), records().stream().map(ContentRecord::offset).toList());
    }

    @Test
    void textSearchFindsARecordByItsHeader() {
        ContentSearchRequest request = new ContentSearchRequest(CLUSTER, TOPIC, ContentFormat.JSON, null, null, null, null,
                text(Op.CONTAINS, "ABC"), null, null, null, null, null);

        run(request);

        assertEquals(List.of(3L), records().stream().map(ContentRecord::offset).toList());
    }

    @Test
    void headerFilterMatchesKeyAndValue() {
        run(req(null, new HeaderFilter("trace", Op.EQUALS, "abc", null), null, null, null, null));
        assertEquals(List.of(3L), records().stream().map(ContentRecord::offset).toList());
        assertEquals("trace", records().get(0).headers().get(0).key());
    }

    @Test
    void headerFilterWithDifferentValueMatchesNothing() {
        run(req(null, new HeaderFilter("trace", Op.EQUALS, "nope", null), null, null, null, null));
        assertTrue(records().isEmpty());
    }

    @Test
    void tombstonesAreShownWithNullValue() {
        run(req(text(Op.EQUALS, "tomb"), null, null, null, null, null));
        assertEquals(1, records().size());
        assertNull(records().get(0).value());
    }

    @Test
    void partitionAndOffsetReadsFromThatOffset() {
        run(req(null, null, null, 0, 5L, 2));
        assertEquals(List.of(5L, 6L), records().stream().map(ContentRecord::offset).toList());
    }

    @Test
    void offsetOutsideRangeReportsTheRange() {
        run(req(null, null, null, 0, 99L, null));
        assertTrue(records().isEmpty());
        assertTrue(done().message().contains("outside the available range"));
    }

    @Test
    void offsetWithoutPartitionIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> run(req(null, null, null, null, 1L, null)));
    }

    @Test
    void unknownTopicIsRejected() {
        ContentSearchRequest request = new ContentSearchRequest(CLUSTER, "nope", ContentFormat.JSON, null, null, null, null,
                null, null, null, null, null, null);
        consumer.updatePartitions("nope", null);

        assertThrows(IllegalArgumentException.class, () -> run(request));
    }

    @Test
    void cancelledSearchEmitsNoRecords() {
        run(service, req(text(Op.CONTAINS, "k"), null, null, null, null, null), () -> true);
        assertTrue(records().isEmpty());
    }

    @Test
    void aTopicTooLargeToSearchIsNotReadAndAsksToNarrowTheSearch() {
        ContentSearchService strict = serviceOver(cluster -> consumer, new ContentSearchSettings(256, 5, 2, 64, 5));

        run(strict, req(text(Op.CONTAINS, "k"), null, null, null, null, null), () -> false);

        assertEquals(1, events.size());
        SearchEvent refine = events.get(0);
        assertEquals("refine", refine.type());
        assertEquals(11, refine.refinement().records());
        assertEquals(11, refine.refinement().partitions().get(0).records());
    }

    @Test
    void aLargeTopicIsSearchedOnceNarrowedToAPartition() {
        ContentSearchService strict = serviceOver(cluster -> consumer, new ContentSearchSettings(256, 5, 2, 64, 5));

        run(strict, req(text(Op.EQUALS, "k4"), null, null, 0, null, null), () -> false);

        assertEquals(List.of(4L), records().stream().map(ContentRecord::offset).toList());
        assertEquals("done", done().type());
    }

    @Nested
    class ChunkCaching {

        private static final int RECORDS = 1_100;
        private final AtomicInteger kafkaSeeks = new AtomicInteger();
        private final Uuid topicId = Uuid.randomUuid();

        /** A consumer over a fixed log that, unlike MockConsumer, can be polled again after its records were returned. */
        private final class ReplayingConsumer extends MockConsumer<byte[], byte[]> {
            ReplayingConsumer() {
                super("earliest");
                updatePartitions(TOPIC, List.of(new PartitionInfo(TOPIC, 0, Node.noNode(), new Node[0], new Node[0])));
                updateBeginningOffsets(Map.of(tp, 0L));
                updateEndOffsets(Map.of(tp, (long) RECORDS));
            }

            @Override
            public synchronized ConsumerRecords<byte[], byte[]> poll(Duration timeout) {
                for (int i = 0; i < RECORDS; i++) {
                    addRecord(new ConsumerRecord<>(TOPIC, 0, i, b("k" + i), b("{\"n\":" + i + "}")));
                }
                return super.poll(timeout);
            }

            @Override
            public synchronized void seek(TopicPartition partition, long offset) {
                kafkaSeeks.incrementAndGet();
                super.seek(partition, offset);
            }
        }

        private ContentSearchService serviceOnTheBigTopic() {
            return serviceOver(cluster -> new ReplayingConsumer(), ContentSearchSettings.DEFAULTS);
        }

        private List<Long> matchedOffsets() {
            return records().stream().map(ContentRecord::offset).toList();
        }

        @Test
        void changingTheFilterDoesNotReadTheCachedChunksFromKafkaAgain() {
            when(catalog.topicId(CLUSTER, TOPIC)).thenReturn(Optional.of(topicId));
            ContentSearchService big = serviceOnTheBigTopic();

            run(big, req(text(Op.EQUALS, "no-such-key"), null, null, null, null, null), () -> false);
            int firstSearch = kafkaSeeks.get();
            events.clear();
            run(big, req(text(Op.EQUALS, "k7"), null, null, null, null, null), () -> false);

            assertEquals(List.of(7L), matchedOffsets());
            assertEquals(3, firstSearch); // two chunks loaded into the cache, plus the live top chunk
            assertEquals(1, kafkaSeeks.get() - firstSearch); // only the live top chunk is read again
        }

        @Test
        void withoutATopicIdNothingIsCached() {
            ContentSearchService big = serviceOnTheBigTopic();

            run(big, req(text(Op.EQUALS, "no-such-key"), null, null, null, null, null), () -> false);
            int firstSearch = kafkaSeeks.get();
            run(big, req(text(Op.EQUALS, "k7"), null, null, null, null, null), () -> false);

            assertEquals(3, firstSearch);
            assertEquals(3, kafkaSeeks.get() - firstSearch);
        }

        @Test
        void aRecreatedTopicDoesNotServeTheOldChunks() {
            when(catalog.topicId(CLUSTER, TOPIC)).thenReturn(Optional.of(topicId), Optional.of(Uuid.randomUuid()));
            ContentSearchService big = serviceOnTheBigTopic();

            run(big, req(text(Op.EQUALS, "no-such-key"), null, null, null, null, null), () -> false);
            int firstSearch = kafkaSeeks.get();
            run(big, req(text(Op.EQUALS, "no-such-key"), null, null, null, null, null), () -> false);

            assertEquals(firstSearch, kafkaSeeks.get() - firstSearch);
        }
    }
}
