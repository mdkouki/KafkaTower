package com.lynra.kafkatower.offload.llm;

import com.embabel.agent.api.common.PromptRunner;
import com.lynra.kafkatower.offload.ContextOffloader;
import com.lynra.kafkatower.offload.ToolResultLimiter;
import com.lynra.kafkatower.offload.bulk.BulkCollectionTools;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.presentation.OffloadingListPresenter;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * {@link ContextOffloader} for the Embabel tool loop: each tool result is bounded by
 {@link ToolResultLimiter}, a long list is opened through {@code bulkOperation}, and an answer
 * written from a snippet is sent back until the list is read. This package is the only part of the
 * module that knows about the Embabel runner.
 */
@Component
public class ToolLoopContextOffloader implements ContextOffloader {

    private static final String GUIDANCE_RESOURCE = "skills/shared/LARGE_RESULTS.md";
    private static final String INLINE_LIMIT_PLACEHOLDER = "{{INLINE_LIMIT}}";
    private static final String MAX_RESULT_CHARS_PLACEHOLDER = "{{MAX_RESULT_CHARS}}";

    private final BulkCollectionTools bulkCollectionTools;
    private final ToolResultLimiter toolResultLimiter;
    private final OffloadRecorder recorder;
    private final String guidance;

    public ToolLoopContextOffloader(BulkCollectionTools bulkCollectionTools, ToolResultLimiter toolResultLimiter,
                                    OffloadRecorder recorder, OffloadingListPresenter presenter) {
        this.bulkCollectionTools = bulkCollectionTools;
        this.toolResultLimiter = toolResultLimiter;
        this.recorder = recorder;
        this.guidance = readGuidance()
                .replace(INLINE_LIMIT_PLACEHOLDER, String.valueOf(presenter.inlineLimit()))
                .replace(MAX_RESULT_CHARS_PLACEHOLDER, String.valueOf(ToolResultLimiter.MAX_CHARS));
    }

    @Override
    public String answer(PromptRunner runner, String question) {
        UnreadCollectionTracker unreadCollections = new UnreadCollectionTracker(recorder);
        PromptRunner guarded = runner
                .withToolObject(bulkCollectionTools)
                .withToolLoopTransformers(toolResultLimiter)
                .withToolCallInspectors(unreadCollections);
        return FullListEnforcer.answer(guarded, question, unreadCollections);
    }

    @Override
    public String guidance() {
        return guidance;
    }

    private static String readGuidance() {
        try {
            return new ClassPathResource(GUIDANCE_RESOURCE).getContentAsString(StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new UncheckedIOException("Offload guidance not found on classpath: " + GUIDANCE_RESOURCE, e);
        }
    }
}
