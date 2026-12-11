package com.lynra.kafkatower.offload.llm;

import com.embabel.agent.api.common.PromptRunner;
import com.lynra.kafkatower.offload.collections.CollectionReference;
import com.lynra.kafkatower.offload.collections.OffloadedCollection;
import com.lynra.kafkatower.offload.presentation.OffloadingListPresenter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Stops a specialist from answering off a snippet. If a tool handed out a collection key that the
 * LLM never opened with {@code bulkOperation}, the LLM is asked again, naming those keys, until it
 * has read them or the follow-up limit is reached. A follow-up only improves an answer that already
 * exists, so when one fails the previous answer is returned instead of losing it.
 */
final class FullListEnforcer {

    static final int MAX_FOLLOW_UPS = 2;

    private static final Logger log = LoggerFactory.getLogger(FullListEnforcer.class);

    private FullListEnforcer() {
    }

    /** {@code runner} must have {@code tracker} registered as a tool-call inspector. */
    static String answer(PromptRunner runner, String question, UnreadCollectionTracker tracker) {
        String answer = runner.createObject(question, String.class);
        for (int followUp = 1; followUp <= MAX_FOLLOW_UPS; followUp++) {
            List<OffloadedCollection> unread = unreadAndNotReferencedIn(answer, tracker);
            if (unread.isEmpty()) {
                return answer;
            }
            log.info("Answer relied on {} unopened collection(s); follow-up {}/{}", unread.size(), followUp, MAX_FOLLOW_UPS);
            Optional<String> improved = followUp(runner, followUpPrompt(question, answer, unread));
            if (improved.isEmpty()) {
                return answer;
            }
            answer = improved.get();
        }
        if (!unreadAndNotReferencedIn(answer, tracker).isEmpty()) {
            log.warn("Answer still relies on unopened collections after {} follow-ups", MAX_FOLLOW_UPS);
        }
        return answer;
    }

    private static Optional<String> followUp(PromptRunner runner, String prompt) {
        try {
            return Optional.of(runner.createObject(prompt, String.class));
        } catch (RuntimeException failure) {
            log.warn("Follow-up failed, keeping the previous answer: {}", failure.toString());
            return Optional.empty();
        }
    }

    /** A collection the answer hands over as a {@link CollectionReference} is delivered whole, so it needs no reading. */
    private static List<OffloadedCollection> unreadAndNotReferencedIn(String answer, UnreadCollectionTracker tracker) {
        return tracker.takeUnread().stream()
                .filter(collection -> !answer.contains(CollectionReference.markerFor(collection.key())))
                .toList();
    }

    private static String followUpPrompt(String question, String previousAnswer, List<OffloadedCollection> unread) {
        String collections = unread.stream()
                .map(collection -> "- collection key " + collection.key() + ": " + collection.title() + " (" + collection.size() + " items)")
                .collect(Collectors.joining("\n"));
        return """
                Original question:
                %s

                Your previous answer:
                %s

                The tools returned only a snippet of the long lists below and you never opened them with
                %s, so your answer may be missing items:
                %s

                Call %s with each key now and retrieve every item the question needs: slice through the
                list, or filter, group or count it first when that answers the question. Then write the
                complete reply. Never say items are "not shown" or "not listed".
                """.formatted(question, previousAnswer, OffloadingListPresenter.BULK_TOOL_NAME, collections,
                OffloadingListPresenter.BULK_TOOL_NAME);
    }
}
