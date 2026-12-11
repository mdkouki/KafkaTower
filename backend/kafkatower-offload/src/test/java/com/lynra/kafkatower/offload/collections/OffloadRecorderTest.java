package com.lynra.kafkatower.offload.collections;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OffloadRecorderTest {

    private static final OffloadedCollection TOPICS = new OffloadedCollection(CollectionKey.random(), "Topics", 9);

    private final OffloadRecorder recorder = new OffloadRecorder();

    @Test
    void aCallReturnsWhatWasOffloadedAndOpenedDuringIt() {
        CollectionKey opened = CollectionKey.random();

        recorder.startCall();
        recorder.offloaded(TOPICS);
        recorder.opened(opened);
        OffloadRecorder.Recording recording = recorder.finishCall();

        assertThat(recording.offloaded()).containsExactly(TOPICS);
        assertThat(recording.opened()).containsExactly(opened);
    }

    @Test
    void eventsOutsideACallAreDropped() {
        recorder.offloaded(TOPICS);
        recorder.startCall();

        assertThat(recorder.finishCall().offloaded()).isEmpty();
    }

    @Test
    void finishingWithoutStartingGivesAnEmptyRecording() {
        OffloadRecorder.Recording recording = recorder.finishCall();

        assertThat(recording.offloaded()).isEmpty();
        assertThat(recording.opened()).isEmpty();
    }

    @Test
    void anInnerCallKeepsItsEventsToItselfAndTheOuterCallKeepsItsOwn() {
        OffloadedCollection inner = new OffloadedCollection(CollectionKey.random(), "Inner", 7);

        recorder.startCall();
        recorder.offloaded(TOPICS);
        recorder.startCall();
        recorder.offloaded(inner);
        OffloadRecorder.Recording innerRecording = recorder.finishCall();
        OffloadRecorder.Recording outerRecording = recorder.finishCall();

        assertThat(innerRecording.offloaded()).containsExactly(inner);
        assertThat(outerRecording.offloaded()).containsExactly(TOPICS);
    }

    @Test
    void callsOnOtherThreadsDoNotSeeEachOthersEvents() throws InterruptedException {
        recorder.startCall();
        Thread other = new Thread(() -> {
            recorder.startCall();
            recorder.offloaded(TOPICS);
            recorder.finishCall();
        });
        other.start();
        other.join();

        assertThat(recorder.finishCall().offloaded()).isEmpty();
    }

    @Test
    void captureReturnsTheResultTogetherWithTheRecording() {
        OffloadRecorder.Captured<String> captured = recorder.capture(() -> {
            recorder.offloaded(TOPICS);
            return "text";
        });

        assertThat(captured.result()).isEqualTo("text");
        assertThat(captured.recording().offloaded()).containsExactly(TOPICS);
    }

    @Test
    void aFailingCallStillClosesItsBracket() {
        assertThatThrownBy(() -> recorder.capture(() -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class);

        recorder.offloaded(TOPICS);
        assertThat(recorder.capture(() -> "next").recording().offloaded()).isEmpty();
    }
}
