package com.lynra.kafkatower.offload;

/** Turns the list references an agent left in its answer into the lists themselves, for the end user. */
public interface CollectionReferenceExpander {

    String expand(String answer);
}
