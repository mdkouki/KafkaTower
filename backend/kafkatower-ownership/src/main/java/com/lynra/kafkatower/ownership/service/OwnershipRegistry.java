package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.domain.TopicOwner;
import com.lynra.kafkatower.ownership.domain.TopicOwnerRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

/** The write side of ownership: sets or clears who owns a topic. Callers record the matching history event. */
@Service
@ConditionalOnTopicOwnershipEnabled
public class OwnershipRegistry {

    private final TopicOwnerRepository owners;
    private final Clock clock;

    public OwnershipRegistry(TopicOwnerRepository owners, Clock clock) {
        this.owners = owners;
        this.clock = clock;
    }

    public void assign(TopicKey topic, Long teamId) {
        Instant now = clock.instant();
        owners.findById(topic).ifPresentOrElse(
                owner -> owner.transferTo(teamId, now),
                () -> owners.save(new TopicOwner(topic, teamId, now)));
    }

    public void clear(TopicKey topic) {
        owners.deleteById(topic);
    }
}
