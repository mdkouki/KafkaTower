package com.lynra.kafkatower.ownership.web;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.content.TopicCatalog;
import com.lynra.kafkatower.ownership.Refusal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Only the names of a cluster's topics, for picking topics to claim. Deliberately not limited by
 * topic access: a team can only claim a topic it can see by name, and unowned topics are hidden elsewhere.
 */
@RestController
@ConditionalOnTopicOwnershipEnabled
@RequestMapping("/api/ownership")
public class TopicNamesController {

    private final TopicCatalog catalog;

    public TopicNamesController(TopicCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/topic-names")
    public List<String> topicNames(@RequestParam String cluster) {
        return catalog.topicNames(cluster)
                .orElseThrow(() -> Refusal.notFound("Unknown cluster."))
                .stream().sorted().toList();
    }
}
