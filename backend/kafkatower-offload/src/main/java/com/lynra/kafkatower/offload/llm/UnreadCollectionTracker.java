package com.lynra.kafkatower.offload.llm;

import com.embabel.agent.api.tool.callback.AfterToolCallContext;
import com.embabel.agent.api.tool.callback.BeforeToolCallContext;
import com.embabel.agent.api.tool.callback.ToolCallInspector;
import com.lynra.kafkatower.offload.collections.CollectionKey;
import com.lynra.kafkatower.offload.collections.OffloadRecorder;
import com.lynra.kafkatower.offload.collections.OffloadedCollection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Remembers, for one request, which collections the tools offloaded and which of them the LLM
 * opened with {@code bulkOperation}. Reads what happened from {@link OffloadRecorder}, never from the
 * tool-result text. Stateful: create one instance per request.
 * <p>
 * A collection offloaded by a call that itself opened another one is an intermediate result of a
 * list the LLM already chose to open, so it is not tracked.
 */
final class UnreadCollectionTracker implements ToolCallInspector {

    private final OffloadRecorder recorder;
    private final Map<CollectionKey, OffloadedCollection> unreadByKey = new LinkedHashMap<>();

    UnreadCollectionTracker(OffloadRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public void beforeToolCall(BeforeToolCallContext context) {
        recorder.startCall();
    }

    @Override
    public void afterToolCall(AfterToolCallContext context) {
        OffloadRecorder.Recording recording = recorder.finishCall();
        synchronized (this) {
            recording.opened().forEach(unreadByKey::remove);
            if (recording.opened().isEmpty()) {
                recording.offloaded().forEach(collection -> unreadByKey.putIfAbsent(collection.key(), collection));
            }
        }
    }

    /** Returns the collections still unopened and forgets them, so each one is demanded at most once. */
    synchronized List<OffloadedCollection> takeUnread() {
        List<OffloadedCollection> unread = new ArrayList<>(unreadByKey.values());
        unreadByKey.clear();
        return unread;
    }
}
