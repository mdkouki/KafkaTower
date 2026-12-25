package com.lynra.kafkatower.service;

import com.lynra.kafkatower.access.AclTopicNames;
import com.lynra.kafkatower.access.TopicAccess;
import com.lynra.kafkatower.model.PrincipalDependencies;
import com.lynra.kafkatower.model.PrincipalDependencies.Related;
import com.lynra.kafkatower.model.UserAclSummary;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Removes the topics a user may not access from ACL data. Principals and consumer groups stay;
 * only the topic names in them are filtered, using the topics the topic registry knows for the cluster.
 */
@Component
public class AclTopicFilter {

    private final TopicAccess topicAccess;
    private final TopicGraphStore topicStore;

    public AclTopicFilter(TopicAccess topicAccess, TopicGraphStore topicStore) {
        this.topicAccess = topicAccess;
        this.topicStore = topicStore;
    }

    /** Tells whether an ACL topic name (PREFIXED ones end in {@code *}) is visible to the user. */
    public Predicate<String> visibleNames(Authentication user, String cluster) {
        if (topicAccess.isUnrestricted(user)) return aclName -> true;
        Set<String> known = topicStore.get(cluster).map(graph -> graph.topicsByName().keySet()).orElse(Set.of());
        return AclTopicNames.visibleFor(topicAccess.filter(user, cluster, known));
    }

    public UserAclSummary apply(Predicate<String> visible, UserAclSummary summary) {
        return new UserAclSummary(summary.principal(),
                only(visible, summary.consumeTopics()),
                only(visible, summary.produceTopics()),
                summary.consumerGroups(),
                summary.transactionalIds());
    }

    public PrincipalDependencies apply(Predicate<String> visible, PrincipalDependencies dependencies) {
        return new PrincipalDependencies(dependencies.principal(),
                visibleRelated(visible, dependencies.upstream()),
                visibleRelated(visible, dependencies.downstream()));
    }

    private static List<Related> visibleRelated(Predicate<String> visible, List<Related> related) {
        return related.stream()
                .map(r -> new Related(r.principal(), only(visible, r.topics())))
                .filter(r -> !r.topics().isEmpty())
                .toList();
    }

    private static List<String> only(Predicate<String> visible, List<String> names) {
        return names.stream().filter(visible).toList();
    }
}
