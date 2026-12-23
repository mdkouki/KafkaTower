package com.lynra.kafkatower.ownership.domain;

public enum OwnershipEventType {
    /** A request gave a previously unowned topic its first owner. */
    CREATED,
    /** A request transferred the topic to another team. */
    CHANGED,
    ADMIN_ASSIGNED,
    ADMIN_REASSIGNED,
    ADMIN_CLEARED,
    /** An admin removed the ownership of a topic that no longer exists in Kafka. */
    PURGED
}
