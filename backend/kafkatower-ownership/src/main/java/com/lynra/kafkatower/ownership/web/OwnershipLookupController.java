package com.lynra.kafkatower.ownership.web;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.Refusal;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.TopicOwnership;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The only ownership access of API-token clients (ROLE_API): who owns a topic, and what a team owns. Read-only. */
@RestController
@ConditionalOnTopicOwnershipEnabled
@RequestMapping("/api/v1/ownership")
public class OwnershipLookupController {

    private final OwnershipLookup lookup;

    public OwnershipLookupController(OwnershipLookup lookup) {
        this.lookup = lookup;
    }

    @GetMapping("/owner")
    public TopicOwnership ownerOfTopic(@RequestParam String cluster, @RequestParam String topic) {
        return lookup.ownerOf(new TopicKey(cluster, topic)).orElseThrow(() -> Refusal.notFound("The topic has no owner."));
    }

    @GetMapping("/team-topics")
    public List<TopicOwnership> topicsOfTeam(@RequestParam String team, @RequestParam(required = false) String cluster) {
        return cluster == null ? lookup.topicsOwnedByTeamNamed(team) : lookup.topicsOwnedByTeamNamed(team, cluster);
    }
}
