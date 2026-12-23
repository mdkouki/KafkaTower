package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.content.TopicCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CatalogTopicExistenceTest {

    private final TopicCatalog catalog = mock(TopicCatalog.class);
    private final CatalogTopicExistence existence = new CatalogTopicExistence(catalog);

    @Test
    void aTopicExistsWhenTheClusterListsIt() {
        when(catalog.topicNames("prod")).thenReturn(Optional.of(Set.of("orders")));

        assertThat(existence.exists("prod", "orders")).isTrue();
        assertThat(existence.exists("prod", "ghost")).isFalse();
    }

    @Test
    void aClusterThatCannotBeAskedIsNotTakenAsProofThatTheTopicIsGone() {
        when(catalog.topicNames("prod")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> existence.exists("prod", "orders"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
    }

    @Test
    void presenceAsksOncePerClusterAndLeavesAnUnreachableClusterUnknown() {
        when(catalog.topicNames("prod")).thenReturn(Optional.of(Set.of("orders")));
        when(catalog.topicNames("down")).thenReturn(Optional.empty());
        var presence = existence.presence("prod", List.of("orders", "ghost", "orders"));

        assertThat(presence).containsOnly(java.util.Map.entry("orders", true), java.util.Map.entry("ghost", false));
        assertThat(existence.presence("down", List.of("x"))).isEmpty();
        verify(catalog, times(1)).topicNames("prod");
    }

    @Test
    void theLimitsDefaultToTheDocumentedValuesAndCanBeConfigured() {
        OwnershipSettings defaults = new OwnershipSettings(OwnershipLimits.DEFAULT_CSV_MAX_ROWS,
                OwnershipLimits.DEFAULT_AGING_THRESHOLD_DAYS);

        assertThat(defaults.csvMaxRows()).isEqualTo(10_000);
        assertThat(defaults.agingThresholdDays()).isEqualTo(14);
        assertThat(OwnershipLimits.MAX_REASON_LENGTH).isEqualTo(1000);
        assertThat(new OwnershipSettings(5, 3).csvMaxRows()).isEqualTo(5);
        assertThat(new MockEnvironment().getProperty("topic-ownership.csv-max-rows")).isNull();
    }
}
