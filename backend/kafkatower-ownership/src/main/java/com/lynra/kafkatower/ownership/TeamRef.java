package com.lynra.kafkatower.ownership;

/** A team as the lookup service reports it: its id and its current name. */
public record TeamRef(long id, String name) {
}
