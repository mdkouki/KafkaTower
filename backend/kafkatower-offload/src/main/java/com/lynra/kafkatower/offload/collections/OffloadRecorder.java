package com.lynra.kafkatower.offload.collections;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Supplier;

/**
 * Typed channel from the code that offloads or opens a collection to whoever watches the tool call
 * that did it, so nobody has to read keys back out of tool-result text.
 * <p>
 * A call is bracketed by {@link #startCall()} and {@link #finishCall()} on the thread that runs the
 * tool, which the Embabel tool loop guarantees for its tool-call inspectors even when tools run in
 * parallel. Outside a bracket, events are dropped. Brackets nest.
 */
@Component
public class OffloadRecorder {

    /** What one tool call offloaded and opened. */
    public record Recording(List<OffloadedCollection> offloaded, List<CollectionKey> opened) {

        static final Recording EMPTY = new Recording(List.of(), List.of());
    }

    public record Captured<T>(T result, Recording recording) {
    }

    private static final class OpenCall {
        private final List<OffloadedCollection> offloaded = new ArrayList<>();
        private final List<CollectionKey> opened = new ArrayList<>();
    }

    private final ThreadLocal<Deque<OpenCall>> openCalls = ThreadLocal.withInitial(ArrayDeque::new);

    public void startCall() {
        openCalls.get().push(new OpenCall());
    }

    public Recording finishCall() {
        Deque<OpenCall> calls = openCalls.get();
        if (calls.isEmpty()) {
            return Recording.EMPTY;
        }
        OpenCall call = calls.pop();
        if (calls.isEmpty()) {
            openCalls.remove();
        }
        return new Recording(List.copyOf(call.offloaded), List.copyOf(call.opened));
    }

    public void offloaded(OffloadedCollection collection) {
        OpenCall call = openCalls.get().peek();
        if (call != null) {
            call.offloaded.add(collection);
        }
    }

    public void opened(CollectionKey key) {
        OpenCall call = openCalls.get().peek();
        if (call != null) {
            call.opened.add(key);
        }
    }

    /** Runs {@code call} as one bracketed call and returns its result with what it recorded. */
    public <T> Captured<T> capture(Supplier<T> call) {
        startCall();
        try {
            T result = call.get();
            return new Captured<>(result, finishCall());
        } catch (RuntimeException failure) {
            finishCall();
            throw failure;
        }
    }
}
