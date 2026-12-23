package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.TopicExistence;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.domain.RequestState;
import com.lynra.kafkatower.ownership.view.RequestView;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/** Adds the live "topic still exists" flag to pending requests; it stays unknown when Kafka cannot be asked. */
@Component
@ConditionalOnTopicOwnershipEnabled
public class PendingTopicChecker {

    private final TopicExistence existence;

    public PendingTopicChecker(TopicExistence existence) {
        this.existence = existence;
    }

    public List<RequestView> check(List<RequestView> views) {
        List<TopicKey> pendingTopics = views.stream().filter(PendingTopicChecker::isPending)
                .map(view -> new TopicKey(view.cluster(), view.topic())).distinct().toList();
        if (pendingTopics.isEmpty()) {
            return views;
        }
        Map<TopicKey, Boolean> presence = TopicPresence.lookup(existence, pendingTopics);
        return views.stream().map(view -> isPending(view)
                ? view.withTopicExists(presence.get(new TopicKey(view.cluster(), view.topic()))) : view).toList();
    }

    private static boolean isPending(RequestView view) {
        return view.state() == RequestState.PENDING;
    }
}
