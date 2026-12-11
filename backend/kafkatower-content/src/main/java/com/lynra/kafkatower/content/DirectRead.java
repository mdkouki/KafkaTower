package com.lynra.kafkatower.content;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.TopicPartition;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** Reads consecutive records from one partition starting at an offset, applying no filter. */
final class DirectRead {

    private static final Duration POLL = Duration.ofMillis(300);
    private static final int MAX_EMPTY_POLLS = 5;

    private final Consumer<byte[], byte[]> consumer;
    private final RecordMatcher matcher;
    private final SearchBudget budget;
    private final java.util.function.Consumer<SearchEvent> sink;

    DirectRead(Consumer<byte[], byte[]> consumer, RecordMatcher matcher, SearchBudget budget,
               java.util.function.Consumer<SearchEvent> sink) {
        this.consumer = consumer;
        this.matcher = matcher;
        this.budget = budget;
        this.sink = sink;
    }

    void read(TopicPartition partition, long offset) {
        long begin = consumer.beginningOffsets(List.of(partition)).get(partition);
        long end = consumer.endOffsets(List.of(partition)).get(partition);
        if (offset < begin || offset >= end) {
            sink.accept(SearchEvent.done(0, 0, "Offset " + offset + " is outside the available range [" + begin + ", " + end + ")"));
            return;
        }
        consumer.assign(List.of(partition));
        consumer.seek(partition, offset);
        int read = 0;
        int emptyPolls = 0;
        while (read < budget.maxResults() && consumer.position(partition) < end && !budget.stopped() && emptyPolls < MAX_EMPTY_POLLS) {
            ConsumerRecords<byte[], byte[]> polled = consumer.poll(POLL);
            emptyPolls = polled.isEmpty() ? emptyPolls + 1 : 0;
            List<ContentRecord> batch = new ArrayList<>();
            for (ConsumerRecord<byte[], byte[]> record : polled.records(partition)) {
                if (read + batch.size() >= budget.maxResults()) break;
                batch.add(matcher.toContent(RawRecord.from(record)));
            }
            read += batch.size();
            if (!batch.isEmpty()) sink.accept(SearchEvent.records(batch));
        }
        sink.accept(SearchEvent.done(read, read, null));
    }
}
