package com.lynra.kafkatower.access;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AllowAllTopicAccessTest {

    private final TopicAccess access = new AllowAllTopicAccess();

    @Test
    void everyTopicIsAccessibleForEveryone() {
        assertThat(access.canAccess(null, "prod", "any")).isTrue();
        assertThat(access.isUnrestricted(null)).isTrue();
        assertThat(access.filter(null, "prod", List.of("a", "b"))).containsExactly("a", "b");
    }
}
