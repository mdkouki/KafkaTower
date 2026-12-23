package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.MemberSource;
import com.lynra.kafkatower.ownership.domain.RequestType;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.service.CreateRequestCommand;
import com.lynra.kafkatower.ownership.service.RequestCreationService;
import com.lynra.kafkatower.ownership.service.TopicSelection;
import com.lynra.kafkatower.ownership.view.TeamView;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TeamServiceTest extends OwnershipDbTest {

    @Autowired
    private RequestCreationService creation;

    private void assertRefused(Runnable action, HttpStatus status, String messagePart) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ResponseStatusException.class, e -> {
            assertThat(e.getStatusCode()).isEqualTo(status);
            assertThat(e.getReason()).contains(messagePart);
        });
    }

    @Test
    void anActiveTeamNameCannotBeUsedTwice() {
        teamService.create("Payments");

        assertRefused(() -> teamService.create("payments"), HttpStatus.CONFLICT, "already taken");
    }

    @Test
    void aBlankOrOverlongNameIsRefused() {
        assertRefused(() -> teamService.create("  "), HttpStatus.UNPROCESSABLE_ENTITY, "1 to 255");
        assertRefused(() -> teamService.create("x".repeat(256)), HttpStatus.UNPROCESSABLE_ENTITY, "1 to 255");
    }

    @Test
    void theNameOfASoftDeletedTeamStaysReserved() {
        TeamView old = teamService.create("Payments");
        teamService.delete(old.id());

        assertRefused(() -> teamService.create("Payments"), HttpStatus.CONFLICT, "already taken");
        assertThat(teamService.all()).isEmpty();
        assertThat(teamRepository.findById(old.id())).get().extracting(Team::isDeleted).isEqualTo(true);
    }

    @Test
    void renamingKeepsTheTeamAndRefusesTakenNames() {
        TeamView payments = teamService.create("Payments");
        teamService.create("Orders");

        TeamView renamed = teamService.rename(payments.id(), "Billing");

        assertThat(renamed.name()).isEqualTo("Billing");
        assertRefused(() -> teamService.rename(payments.id(), "orders"), HttpStatus.CONFLICT, "already taken");
        assertThat(teamService.rename(payments.id(), "billing").name()).isEqualTo("billing");
    }

    @Test
    void aTeamMayHaveNoMembersAndIsFlaggedForIt() {
        TeamView created = teamService.create("Empty");

        assertThat(created.noMembers()).isTrue();
    }

    @Test
    void onlyKnownUsersCanBeAddedAndMembersShowTheirSource() {
        TeamView team = teamService.create("Payments");
        userRepository.save(new com.lynra.kafkatower.ownership.domain.KnownUser("alice", "Alice A", clock.instant()));

        assertRefused(() -> teamService.addMember(team.id(), "ghost"), HttpStatus.UNPROCESSABLE_ENTITY, "never signed in");
        TeamView withAlice = teamService.addMember(team.id(), "alice");

        assertThat(withAlice.noMembers()).isFalse();
        assertThat(withAlice.members()).singleElement().satisfies(m -> {
            assertThat(m.displayName()).isEqualTo("Alice A");
            assertThat(m.source()).isEqualTo(MemberSource.DIRECT);
        });
    }

    @Test
    void removingAMemberIsAlwaysAllowedEvenFromATeamThatOwnsTopics() {
        Team payments = team("Payments");
        memberOf("alice", payments);
        owns(payments, "orders");

        TeamView after = teamService.removeMember(payments.getId(), "alice");

        assertThat(after.members()).isEmpty();
        assertThat(after.noMembers()).isTrue();
    }

    @Test
    void linkedGroupsAreReplacedAsAWhole() {
        TeamView team = teamService.create("Payments");

        teamService.linkGroups(team.id(), List.of("pay-devs", " pay-ops ", "pay-devs", ""));
        TeamView relinked = teamService.linkGroups(team.id(), List.of("pay-ops"));

        assertThat(relinked.groups()).containsExactly("pay-ops");
    }

    @Test
    void deletingATeamThatOwnsTopicsIsRefusedAndListsThem() {
        Team payments = team("Payments");
        owns(payments, "orders");

        assertRefused(() -> teamService.delete(payments.getId()), HttpStatus.CONFLICT, "prod/orders");
    }

    @Test
    void deletingATeamWithPendingRequestsIsRefusedForInitiatorAndCounterparty() {
        Team payments = team("Payments");
        Team billing = team("Billing");
        Viewer alice = memberOf("alice", payments);
        owns(billing, "orders");
        creation.create(alice, new CreateRequestCommand(RequestType.TAKE, payments.getId(), null,
                new TopicSelection(CLUSTER, List.of("orders"), null), "we run it"));

        assertRefused(() -> teamService.delete(payments.getId()), HttpStatus.CONFLICT, "pending request");
        assertRefused(() -> teamService.delete(billing.getId()), HttpStatus.CONFLICT, "pending request");
    }

    @Test
    void aDeletedTeamStillResolvesInTheOptionsWhenAsked() {
        TeamView gone = teamService.create("Gone");
        teamService.create("Here");
        teamService.delete(gone.id());

        assertThat(teamService.options(false)).extracting("name").containsExactly("Here");
        assertThat(teamService.options(true)).extracting("name").containsExactly("Gone", "Here");
    }

    @Test
    void aUserSeesOnlyTheTeamsTheyBelongTo() {
        Team payments = team("Payments");
        team("Orders");
        Viewer alice = memberOf("alice", payments);

        assertThat(teamService.of(alice)).extracting(TeamView::name).containsExactly("Payments");
    }

    @Test
    void editingADeletedOrUnknownTeamIsNotFound() {
        TeamView gone = teamService.create("Gone");
        teamService.delete(gone.id());

        assertRefused(() -> teamService.rename(gone.id(), "Back"), HttpStatus.NOT_FOUND, "no team");
        assertRefused(() -> teamService.rename(9999, "Back"), HttpStatus.NOT_FOUND, "no team");
    }
}
