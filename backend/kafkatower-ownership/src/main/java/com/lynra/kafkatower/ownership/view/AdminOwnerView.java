package com.lynra.kafkatower.ownership.view;

/** An owner as admins see it, flagged when the topic has since vanished from Kafka (null: the cluster could not be asked). */
public record AdminOwnerView(OwnerView owner, Boolean topicExists) {
}
