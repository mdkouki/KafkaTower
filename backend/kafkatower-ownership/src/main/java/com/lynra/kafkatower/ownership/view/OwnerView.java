package com.lynra.kafkatower.ownership.view;

import com.lynra.kafkatower.ownership.TopicOwnership;

import java.time.Instant;

public record OwnerView(String cluster, String topic, long teamId, String teamName, Instant assignedAt) {

    public static OwnerView of(TopicOwnership ownership) {
        return new OwnerView(ownership.topic().cluster(), ownership.topic().topic(), ownership.owner().id(),
                ownership.owner().name(), ownership.assignedAt());
    }
}
