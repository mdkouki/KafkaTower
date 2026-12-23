package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.RequestType;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.service.AdminOwnershipService;
import com.lynra.kafkatower.ownership.service.BatchDecisionService;
import com.lynra.kafkatower.ownership.service.CreateRequestCommand;
import com.lynra.kafkatower.ownership.service.TopicOwnershipHistory;
import com.lynra.kafkatower.ownership.service.RequestCreationService;
import com.lynra.kafkatower.ownership.service.RequestDecisionService;
import com.lynra.kafkatower.ownership.service.RequestQueryService;
import com.lynra.kafkatower.ownership.service.TopicSelection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Shared helpers for the tests that file and decide requests. */
abstract class RequestDbTest extends OwnershipDbTest {

    @Autowired
    protected RequestCreationService creation;
    @Autowired
    protected RequestDecisionService decisions;
    @Autowired
    protected BatchDecisionService batches;
    @Autowired
    protected AdminOwnershipService direct;
    @Autowired
    protected RequestQueryService queries;
    @Autowired
    protected TopicOwnershipHistory history;

    protected List<OwnershipRequest> take(Viewer by, Team team, String reason, String... topics) {
        return creation.create(by, new CreateRequestCommand(RequestType.TAKE, team.getId(), null,
                new TopicSelection(CLUSTER, List.of(topics), null), reason));
    }

    protected List<OwnershipRequest> handover(Viewer by, Team from, Team to, String reason, String... topics) {
        return creation.create(by, new CreateRequestCommand(RequestType.HANDOVER, from.getId(), to.getId(),
                new TopicSelection(CLUSTER, List.of(topics), null), reason));
    }

    protected OwnershipRequest takeOne(Viewer by, Team team, String topic) {
        return take(by, team, "we need it", topic).get(0);
    }

    protected static void assertRefused(Runnable action, HttpStatus status, String messagePart) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class, e -> {
            assertThat(e.getStatusCode()).isEqualTo(status);
            assertThat(e.getReason()).contains(messagePart);
        });
    }

    protected Long ownerIdOf(String topicName) {
        return lookup.ownerOf(topic(topicName)).map(o -> o.owner().id()).orElse(null);
    }
}
