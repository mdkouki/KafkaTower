package com.lynra.kafkatower.offload.collections;

import java.util.regex.Pattern;

/**
 * The marker {@code [[collection:KEY]]} a specialist writes in its reply instead of retyping a long
 * stored list. It travels through the orchestrator's answer untouched and is replaced by the list
 * itself ({@link StoredCollectionExpander}) once the final answer is complete.
 */
public final class CollectionReference {

    public static final Pattern PATTERN = Pattern.compile("\\[\\[collection:([0-9a-fA-F.]+)]]");

    private CollectionReference() {
    }

    public static String markerFor(CollectionKey key) {
        return "[[collection:" + key.value() + "]]";
    }
}
