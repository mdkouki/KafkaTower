package com.lynra.kafkatower.offload.llm;

import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.api.tool.callback.AfterToolCallContext;
import com.embabel.agent.api.tool.callback.BeforeToolCallContext;
import com.embabel.chat.ToolCall;
import com.lynra.kafkatower.offload.collections.CollectionKey;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.collections.OffloadedCollection;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class UnreadCollectionTrackerTest {

    private final OffloadRecorder recorder = new OffloadRecorder();
    private final UnreadCollectionTracker tracker = new UnreadCollectionTracker(recorder);

    private final OffloadedCollection topics = new OffloadedCollection(CollectionKey.random(), "Topics", 9);
    private final OffloadedCollection producers = new OffloadedCollection(CollectionKey.random(), "producers", 7);

    private void toolCall(String tool, Consumer<OffloadRecorder> body) {
        ToolCall call = new ToolCall("id", tool, "{}");
        tracker.beforeToolCall(new BeforeToolCallContext(call));
        body.accept(recorder);
        tracker.afterToolCall(new AfterToolCallContext(call, Tool.Result.text("result"), "result", 1L));
    }

    @Test
    void nothingIsUnreadWhenNoToolOffloadedAList() {
        toolCall("findTopics", ignored -> { });

        assertThat(tracker.takeUnread()).isEmpty();
    }

    @Test
    void anOffloadedCollectionIsUnreadUntilOpened() {
        toolCall("findTopics", offload -> offload.offloaded(topics));
        toolCall("whoUsesTopic", offload -> offload.offloaded(producers));

        assertThat(tracker.takeUnread()).containsExactly(topics, producers);
    }

    @Test
    void openingACollectionMarksItRead() {
        toolCall("findTopics", offload -> offload.offloaded(topics));

        toolCall("bulkOperation", offload -> offload.opened(topics.key()));

        assertThat(tracker.takeUnread()).isEmpty();
    }

    @Test
    void collectionsOffloadedWhileOpeningAnotherAreIntermediateResultsAndNotDemanded() {
        toolCall("bulkOperation", offload -> {
            offload.opened(topics.key());
            offload.offloaded(producers);
        });

        assertThat(tracker.takeUnread()).isEmpty();
    }

    @Test
    void takingUnreadForgetsThemSoEachCollectionIsDemandedOnce() {
        toolCall("findTopics", offload -> offload.offloaded(topics));

        assertThat(tracker.takeUnread()).hasSize(1);
        assertThat(tracker.takeUnread()).isEmpty();
    }

    @Test
    void theSameCollectionOffloadedTwiceIsDemandedOnce() {
        toolCall("findTopics", offload -> offload.offloaded(topics));
        toolCall("findTopics", offload -> offload.offloaded(topics));

        assertThat(tracker.takeUnread()).isEqualTo(List.of(topics));
    }
}
