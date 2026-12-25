package com.lynra.kafkatower.ownership.web;

import com.lynra.kafkatower.content.TopicCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TopicNamesControllerTest {

    private final TopicCatalog catalog = mock(TopicCatalog.class);
    private final TopicNamesController controller = new TopicNamesController(catalog);

    @Test
    void listsEveryTopicNameOfTheClusterSorted() {
        when(catalog.topicNames("prod")).thenReturn(Optional.of(Set.of("b.topic", "a.topic", "c.topic")));

        assertThat(controller.topicNames("prod")).containsExactly("a.topic", "b.topic", "c.topic");
    }

    @Test
    void anUnknownClusterIs404() {
        when(catalog.topicNames("nowhere")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.topicNames("nowhere"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
