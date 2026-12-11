package com.lynra.kafkatower.offload.llm;

import com.embabel.agent.api.common.PromptRunner;
import com.embabel.agent.api.tool.Tool;
import com.embabel.agent.api.tool.callback.AfterToolCallContext;
import com.embabel.agent.api.tool.callback.BeforeToolCallContext;
import com.embabel.agent.api.tool.callback.ToolCallInspector;
import com.embabel.chat.ToolCall;
import com.lynra.kafkatower.offload.bulk.BulkCollectionTools;
import com.lynra.kafkatower.offload.collections.CollectionKey;
import com.lynra.kafkatower.offload.collections.CollectionStore;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.collections.OffloadedCollection;
import com.lynra.kafkatower.offload.presentation.OffloadingListPresenter;
import com.lynra.kafkatower.offload.ToolResultLimiter;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class ToolLoopContextOffloaderTest {

    private static final int INLINE_LIMIT = 7;

    private final BulkCollectionTools bulkCollectionTools = mock(BulkCollectionTools.class);
    private final ToolResultLimiter toolResultLimiter = mock(ToolResultLimiter.class);
    private final OffloadRecorder recorder = new OffloadRecorder();
    private final ToolLoopContextOffloader offloader = new ToolLoopContextOffloader(bulkCollectionTools,
            toolResultLimiter, recorder, new OffloadingListPresenter(mock(CollectionStore.class), recorder, INLINE_LIMIT));
    private final PromptRunner runner = mock(PromptRunner.class, Answers.RETURNS_SELF);
    private final List<ToolCallInspector> inspectors = new ArrayList<>();

    private void recordInspectors() {
        doAnswer(call -> {
            for (Object inspector : call.getArguments()) {
                inspectors.add((ToolCallInspector) inspector);
            }
            return runner;
        }).when(runner).withToolCallInspectors(any(ToolCallInspector[].class));
    }

    private void toolCall(String tool, Runnable body) {
        ToolCall call = new ToolCall("id", tool, "{}");
        inspectors.forEach(inspector -> inspector.beforeToolCall(new BeforeToolCallContext(call)));
        body.run();
        AfterToolCallContext context = new AfterToolCallContext(call, Tool.Result.text("result"), "result", 1L);
        inspectors.forEach(inspector -> inspector.afterToolCall(context));
    }

    @Test
    void theSpecialistGetsTheBulkToolAndTheLimiterOnItsRunner() {
        doAnswer(call -> "answer").when(runner).createObject("q", String.class);

        assertThat(offloader.answer(runner, "q")).isEqualTo("answer");

        verify(runner).withToolObject(bulkCollectionTools);
        verify(runner).withToolLoopTransformers(toolResultLimiter);
    }

    @Test
    void anAnswerWrittenFromASnippetIsSentBackUntilTheListIsOpened() {
        recordInspectors();
        OffloadedCollection topics = new OffloadedCollection(CollectionKey.random(), "Topics", 6);
        doAnswer(call -> {
            toolCall("findTopics", () -> recorder.offloaded(topics));
            return "5 of 6 topics";
        }).when(runner).createObject("q", String.class);
        doAnswer(call -> {
            toolCall("bulkOperation", () -> recorder.opened(topics.key()));
            return "all 6 topics";
        }).when(runner).createObject(org.mockito.ArgumentMatchers.startsWith("Original question"), eq(String.class));

        assertThat(offloader.answer(runner, "q")).isEqualTo("all 6 topics");

        verify(runner, times(2)).createObject(any(String.class), eq(String.class));
    }

    @Test
    void theGuidanceStatesTheConfiguredLimits() {
        assertThat(offloader.guidance())
                .contains("max " + INLINE_LIMIT + " items", "over " + ToolResultLimiter.MAX_CHARS, "bulkOperation")
                .doesNotContain("{{");
    }
}
