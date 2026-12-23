package com.lynra.kafkatower.ownership.view;

/** The outcome of one request or topic within a bulk operation; partial success is normal. */
public record ItemResult(Long requestId, String cluster, String topic, boolean success, String message) {

    public static ItemResult ok(Long requestId, String cluster, String topic) {
        return new ItemResult(requestId, cluster, topic, true, null);
    }

    public static ItemResult failed(Long requestId, String cluster, String topic, String message) {
        return new ItemResult(requestId, cluster, topic, false, message);
    }
}
