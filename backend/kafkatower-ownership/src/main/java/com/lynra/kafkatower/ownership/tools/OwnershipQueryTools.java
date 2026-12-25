package com.lynra.kafkatower.ownership.tools;

import com.embabel.agent.api.annotation.EmbabelComponent;
import com.embabel.agent.api.annotation.LlmTool;
import com.lynra.kafkatower.access.AssistantCaller;
import com.lynra.kafkatower.access.TopicAccess;
import com.lynra.kafkatower.config.ConditionalOnAssistantEnabled;
import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.TopicOwnership;
import org.springframework.stereotype.Service;

import java.util.List;

/** Read-only assistant tools over the same lookup as the {@code /api/v1/ownership} API. */
@Service
@EmbabelComponent
@ConditionalOnAssistantEnabled
@ConditionalOnTopicOwnershipEnabled
public class OwnershipQueryTools {

    private final OwnershipLookup lookup;

    private final TopicAccess topicAccess;

    public OwnershipQueryTools(OwnershipLookup lookup, TopicAccess topicAccess) {
        this.lookup = lookup;
        this.topicAccess = topicAccess;
    }

    @LlmTool(description = """
            Which team owns a topic. Ownership is informational (it grants nothing).
            Parameter clusterName: name of the Kafka cluster. Parameter topic: exact topic name.
            """)
    public String whoOwnsTopic(String clusterName, String topic) {
        if (!topicAccess.canAccess(AssistantCaller.current(), clusterName, topic)) {
            return noOwner(clusterName, topic);
        }
        return lookup.ownerOf(new TopicKey(clusterName, topic))
                .map(ownership -> "Topic '" + topic + "' on '" + clusterName + "' is owned by team '" + ownership.owner().name()
                        + "' since " + ownership.assignedAt() + ".")
                .orElse(noOwner(clusterName, topic));
    }

    /** Said for an unowned topic and for one the caller may not access, so the two cannot be told apart. */
    private static String noOwner(String clusterName, String topic) {
        return "Topic '" + topic + "' on '" + clusterName + "' has no owner.";
    }

    @LlmTool(description = """
            The topics a team owns, in every cluster or in one. Ownership is informational (it grants nothing).
            Parameter teamName: the team's name. Parameter clusterName: optional cluster name, empty for all clusters.
            """)
    public String topicsOfTeam(String teamName, String clusterName) {
        boolean anyCluster = clusterName == null || clusterName.isBlank();
        List<TopicOwnership> owned = (anyCluster ? lookup.topicsOwnedByTeamNamed(teamName)
                : lookup.topicsOwnedByTeamNamed(teamName, clusterName)).stream()
                .filter(ownership -> topicAccess.canAccess(AssistantCaller.current(), ownership.topic().cluster(), ownership.topic().topic()))
                .toList();
        if (owned.isEmpty()) {
            return "Team '" + teamName + "' owns no topics" + (anyCluster ? "" : " in cluster '" + clusterName + "'")
                    + " (or there is no such team).";
        }
        return "Team '" + teamName + "' owns " + owned.size() + " topic(s):\n" + String.join("\n",
                owned.stream().map(ownership -> "  " + ownership.topic().cluster() + " / " + ownership.topic().topic()).toList());
    }
}
