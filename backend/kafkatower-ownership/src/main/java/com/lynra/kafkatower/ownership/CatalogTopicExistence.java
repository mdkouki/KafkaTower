package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.content.TopicCatalog;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Existence by the existing live topic lookup: one topic listing per cluster. */
@Component
@ConditionalOnTopicOwnershipEnabled
public class CatalogTopicExistence implements TopicExistence {

    private final TopicCatalog catalog;

    public CatalogTopicExistence(TopicCatalog catalog) {
        this.catalog = catalog;
    }

    @Override
    public boolean exists(String cluster, String topicName) {
        return catalog.topicNames(cluster)
                .orElseThrow(() -> Refusal.unavailable("Cluster '" + cluster + "' cannot be reached, so the topic cannot be checked."))
                .contains(topicName);
    }

    @Override
    public Map<String, Boolean> presence(String cluster, Collection<String> topicNames) {
        return catalog.topicNames(cluster)
                .map(existingNames -> topicNames.stream().distinct()
                        .collect(Collectors.toMap(Function.identity(), existingNames::contains)))
                .orElseGet(Map::of);
    }
}
