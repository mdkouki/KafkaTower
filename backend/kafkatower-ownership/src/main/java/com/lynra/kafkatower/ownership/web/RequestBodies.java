package com.lynra.kafkatower.ownership.web;

import com.lynra.kafkatower.ownership.domain.DecisionKind;
import com.lynra.kafkatower.ownership.domain.RequestType;
import com.lynra.kafkatower.ownership.service.TopicSelection;

import java.util.List;

/** The JSON bodies of the ownership endpoints. */
final class RequestBodies {

    private RequestBodies() {
    }

    /** {@code topics} may be empty when {@code topicsOfTeamId} selects every topic that team owns in the cluster. */
    record Selection(String cluster, List<String> topics, Long topicsOfTeamId) {
        TopicSelection toSelection() {
            return new TopicSelection(cluster, topics, topicsOfTeamId);
        }
    }

    record CreateRequest(RequestType type, long teamId, Long receivingTeamId, Selection topics, String reason) {
    }

    record Decision(DecisionKind decision, String comment) {
    }

    record Comment(String comment) {
    }

    record TeamName(String name) {
    }

    record Groups(List<String> groups) {
    }

    record Member(String userId) {
    }

    record Assign(Selection topics, long teamId, String comment) {
    }

    record Clear(Selection topics, String comment) {
    }
}
