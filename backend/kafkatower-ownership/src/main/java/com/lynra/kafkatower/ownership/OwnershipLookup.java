package com.lynra.kafkatower.ownership;

import java.util.List;
import java.util.Optional;

/**
 * The single read entry point for who owns what. Everything that needs an owner (the UI, the API
 * lookup, the assistant tools, request validation) asks here, so a later permission check has one
 * place to hook into.
 */
public interface OwnershipLookup {

    Optional<TopicOwnership> ownerOf(TopicKey topic);

    /** Every owned topic of a cluster, ordered by topic name. */
    List<TopicOwnership> ownershipsIn(String cluster);

    /** Every topic a team owns, ordered by cluster then topic name. */
    List<TopicOwnership> topicsOwnedBy(long teamId);

    /** The topics a team owns in one cluster, ordered by topic name. */
    List<TopicOwnership> topicsOwnedBy(long teamId, String cluster);

    /** The topics an active team owns, found by its name (case-insensitive); empty for an unknown team. */
    List<TopicOwnership> topicsOwnedByTeamNamed(String teamName);

    /** Like {@link #topicsOwnedByTeamNamed(String)}, restricted to one cluster. */
    List<TopicOwnership> topicsOwnedByTeamNamed(String teamName, String cluster);
}
