package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.ownership.TopicExistence;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.domain.RequestState;
import com.lynra.kafkatower.ownership.view.RequestView;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PendingTopicCheckerTest {

    private final TopicExistence existence = mock(TopicExistence.class);
    private final PendingTopicChecker checker = new PendingTopicChecker(existence);

    private static RequestView view(RequestState state, String topic) {
        return new RequestView(1, null, null, state, "prod", topic, null, null, List.of(), null, List.of(), null,
                "u", "U", "why", null, 0, false, null, false, false, null);
    }

    @Test
    void pendingRequestsGetTheLiveVerdictAndUnknownStaysUnknown() {
        when(existence.presence(eq("prod"), anyCollection())).thenReturn(Map.of("alive", true, "gone", false));

        List<RequestView> checked = checker.check(List.of(view(RequestState.PENDING, "alive"),
                view(RequestState.PENDING, "gone"), view(RequestState.PENDING, "unknown")));

        assertThat(checked).extracting(RequestView::topicExists).containsExactly(true, false, null);
    }

    @Test
    void treatedRequestsAreNotCheckedAgainstKafka() {
        List<RequestView> checked = checker.check(List.of(view(RequestState.APPROVED, "alive")));

        assertThat(checked.get(0).topicExists()).isNull();
        verifyNoInteractions(existence);
    }
}
