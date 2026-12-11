package com.lynra.kafkatower.offload.llm;

import com.embabel.agent.api.common.PromptRunner;
import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.api.tool.callback.AfterToolCallContext;
import com.embabel.agent.api.tool.callback.BeforeToolCallContext;
import com.embabel.chat.ToolCall;
import com.lynra.kafkatower.offload.collections.CollectionKey;
import com.lynra.kafkatower.offload.collections.CollectionReference;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.collections.OffloadedCollection;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FullListEnforcerTest {

    private final PromptRunner runner = mock(PromptRunner.class);
    private final OffloadRecorder recorder = new OffloadRecorder();
    private final UnreadCollectionTracker tracker = new UnreadCollectionTracker(recorder);

    private OffloadedCollection toolOffloaded(String tool, String title, int size) {
        OffloadedCollection collection = new OffloadedCollection(CollectionKey.random(), title, size);
        ToolCall call = new ToolCall("id", tool, "{}");
        tracker.beforeToolCall(new BeforeToolCallContext(call));
        recorder.offloaded(collection);
        tracker.afterToolCall(new AfterToolCallContext(call, Tool.Result.text("result"), "result", 1L));
        return collection;
    }

    @Test
    void anAnswerWithNoUnopenedCollectionIsReturnedAsIs() {
        when(runner.createObject("q", String.class)).thenReturn("complete");

        assertThat(FullListEnforcer.answer(runner, "q", tracker)).isEqualTo("complete");

        verify(runner, times(1)).createObject(any(String.class), eq(String.class));
    }

    @Test
    void anUnopenedCollectionTriggersAFollowUpNamingTheKeyAndThePreviousAnswer() {
        OffloadedCollection[] topics = new OffloadedCollection[1];
        when(runner.createObject("q", String.class)).thenAnswer(call -> {
            topics[0] = toolOffloaded("findTopics", "Topics in cluster a", 6);
            return "5 of 6 topics";
        });
        when(runner.createObject(org.mockito.ArgumentMatchers.startsWith("Original question"), eq(String.class)))
                .thenReturn("all 6 topics");

        assertThat(FullListEnforcer.answer(runner, "q", tracker)).isEqualTo("all 6 topics");

        ArgumentCaptor<String> prompts = ArgumentCaptor.forClass(String.class);
        verify(runner, times(2)).createObject(prompts.capture(), eq(String.class));
        assertThat(prompts.getAllValues().get(1)).contains(topics[0].key().value()).contains("Topics in cluster a")
                .contains("6 items").contains("5 of 6 topics").contains("bulkOperation");
    }

    @Test
    void aFailingFollowUpKeepsThePreviousAnswerInsteadOfLosingIt() {
        when(runner.createObject("q", String.class)).thenAnswer(call -> {
            toolOffloaded("findTopics", "Topics in cluster a", 6);
            return "5 of 6 topics";
        });
        when(runner.createObject(org.mockito.ArgumentMatchers.startsWith("Original question"), eq(String.class)))
                .thenThrow(new IllegalStateException("429 Too Many Requests"));

        assertThat(FullListEnforcer.answer(runner, "q", tracker)).isEqualTo("5 of 6 topics");

        verify(runner, times(2)).createObject(any(String.class), eq(String.class));
    }

    @Test
    void aFailureOfTheFirstAnswerStillPropagates() {
        when(runner.createObject("q", String.class)).thenThrow(new IllegalStateException("429 Too Many Requests"));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> FullListEnforcer.answer(runner, "q", tracker))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aSecondFollowUpFailingKeepsTheFirstFollowUpsAnswer() {
        when(runner.createObject("q", String.class)).thenAnswer(call -> {
            toolOffloaded("findTopics", "Topics in cluster a", 6);
            return "5 of 6 topics";
        });
        when(runner.createObject(org.mockito.ArgumentMatchers.startsWith("Original question"), eq(String.class)))
                .thenAnswer(call -> {
                    toolOffloaded("findTopics", "Topics in cluster b", 9);
                    return "partly improved";
                })
                .thenThrow(new IllegalStateException("429 Too Many Requests"));

        assertThat(FullListEnforcer.answer(runner, "q", tracker)).isEqualTo("partly improved");
    }

    @Test
    void followUpsAreCappedWhenTheModelKeepsIgnoringTheCollections() {
        when(runner.createObject(any(String.class), eq(String.class))).thenAnswer(call -> {
            toolOffloaded("findTopics", "Topics", 6);
            return "still partial";
        });

        assertThat(FullListEnforcer.answer(runner, "q", tracker)).isEqualTo("still partial");

        verify(runner, times(1 + FullListEnforcer.MAX_FOLLOW_UPS)).createObject(any(String.class), eq(String.class));
    }

    @Test
    void anAnswerThatHandsOverTheCollectionAsAReferenceNeedsNoFollowUp() {
        CollectionKey[] key = new CollectionKey[1];
        when(runner.createObject("q", String.class)).thenAnswer(call -> {
            key[0] = toolOffloaded("findTopics", "Topics", 60).key();
            return "60 topics:\n" + CollectionReference.markerFor(key[0]);
        });

        assertThat(FullListEnforcer.answer(runner, "q", tracker)).endsWith("[[collection:" + key[0].value() + "]]");

        verify(runner, times(1)).createObject(any(String.class), eq(String.class));
    }
}
