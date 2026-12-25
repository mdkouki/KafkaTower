package com.lynra.kafkatower.ownership.access;

import com.lynra.kafkatower.access.TopicAccess;
import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.service.ViewerResolver;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Admins reach every topic; anyone else reaches the topics that at least one {@link TopicAccessSource}
 * grants. A new way to gain access is a new source bean, not a change here. Evaluated on each call,
 * so a change of ownership applies at once.
 */
@Component
@ConditionalOnTopicOwnershipEnabled
public class OwnershipTopicAccess implements TopicAccess {

    private final ViewerResolver viewerResolver;
    private final List<TopicAccessSource> sources;

    public OwnershipTopicAccess(ViewerResolver viewerResolver, List<TopicAccessSource> sources) {
        this.viewerResolver = viewerResolver;
        this.sources = sources;
    }

    @Override
    public boolean canAccess(Authentication user, String cluster, String topic) {
        if (user == null) {
            return false;
        }
        Viewer viewer = viewerResolver.resolve(user);
        TopicKey key = new TopicKey(cluster, topic);
        return viewer.admin() || sources.stream().anyMatch(source -> source.grants(viewer, key));
    }

    @Override
    public boolean isUnrestricted(Authentication user) {
        return user != null && viewerResolver.resolve(user).admin();
    }

    @Override
    public List<String> filter(Authentication user, String cluster, Collection<String> topics) {
        if (user == null) {
            return List.of();
        }
        Viewer viewer = viewerResolver.resolve(user);
        if (viewer.admin()) {
            return List.copyOf(topics);
        }
        Set<String> granted = sources.stream()
                .flatMap(source -> source.grantedAmong(viewer, cluster, topics).stream())
                .collect(Collectors.toSet());
        return topics.stream().filter(granted::contains).toList();
    }
}
