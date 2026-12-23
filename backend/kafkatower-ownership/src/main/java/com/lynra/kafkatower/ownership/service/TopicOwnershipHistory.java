package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.domain.OwnershipEvent;
import com.lynra.kafkatower.ownership.domain.OwnershipEventRepository;
import com.lynra.kafkatower.ownership.view.HistoryEntryView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** The append-only ownership history of topics: events are added, never changed or removed. */
@Service
@ConditionalOnTopicOwnershipEnabled
public class TopicOwnershipHistory {

    private final OwnershipEventRepository ownershipEventRepository;

    public TopicOwnershipHistory(OwnershipEventRepository ownershipEventRepository) {
        this.ownershipEventRepository = ownershipEventRepository;
    }

    @Transactional
    public void append(OwnershipEvent event) {
        ownershipEventRepository.save(event);
    }

    @Transactional(readOnly = true)
    public List<HistoryEntryView> historyOf(TopicKey topic) {
        return ownershipEventRepository.findByClusterAndTopicOrderByOccurredAtAscIdAsc(topic.cluster(), topic.topic()).stream()
                .map(TopicOwnershipHistory::toView).toList();
    }

    private static HistoryEntryView toView(OwnershipEvent event) {
        return new HistoryEntryView(event.getId(), event.getEventType(), event.getTeamName(), event.getPreviousTeamName(),
                event.getRequestId(), event.getRequesterName(), event.getRequestedAt(), event.getActorName(), event.getOccurredAt(),
                event.getComment());
    }
}
