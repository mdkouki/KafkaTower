package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.MemberSource;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.service.KnownUserService;
import com.lynra.kafkatower.ownership.service.TeamMembershipSync;
import com.lynra.kafkatower.ownership.view.MemberView;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class TeamMembershipSyncTest extends OwnershipDbTest {

    @Autowired
    private TeamMembershipSync sync;
    @Autowired
    private KnownUserService knownUsers;

    private List<MemberView> membersOf(Team team) {
        return teamService.all().stream().filter(t -> t.id() == team.getId()).findFirst().orElseThrow().members();
    }

    private void login(String user, Set<String> groups, boolean caseInsensitive) {
        knownUsers.signedIn(user, "Name of " + user);
        sync.sync(user, groups, caseInsensitive);
    }

    @Test
    void aLoginAddsTheUserToEveryTeamLinkedToOneOfTheirGroups() {
        Team payments = team("Payments");
        Team orders = team("Orders");
        team("Unlinked");
        teamService.linkGroups(payments.getId(), List.of("pay-devs"));
        teamService.linkGroups(orders.getId(), List.of("ord-devs", "pay-devs"));

        login("alice", Set.of("pay-devs"), false);

        assertThat(membersOf(payments)).singleElement().extracting(MemberView::source).isEqualTo(MemberSource.GROUP);
        assertThat(membersOf(orders)).singleElement().extracting(MemberView::userId).isEqualTo("alice");
        assertThat(teamService.of(viewerResolver.resolve(authentication("alice")))).hasSize(2);
    }

    @Test
    void aLoginRemovesGroupMembershipsTheUserNoLongerHasButKeepsDirectOnes() {
        Team payments = team("Payments");
        Team orders = team("Orders");
        teamService.linkGroups(payments.getId(), List.of("pay-devs"));
        teamService.linkGroups(orders.getId(), List.of("ord-devs"));
        login("alice", Set.of("pay-devs", "ord-devs"), false);
        teamService.addMember(orders.getId(), "alice");

        login("alice", Set.of(), false);

        assertThat(membersOf(payments)).isEmpty();
        assertThat(membersOf(orders)).singleElement().extracting(MemberView::source).isEqualTo(MemberSource.DIRECT);
    }

    @Test
    void aDirectAndGroupMembershipIsReportedAsBoth() {
        Team payments = team("Payments");
        teamService.linkGroups(payments.getId(), List.of("pay-devs"));
        knownUsers.signedIn("alice", "Alice");
        teamService.addMember(payments.getId(), "alice");

        sync.sync("alice", Set.of("pay-devs"), false);

        assertThat(membersOf(payments)).singleElement().extracting(MemberView::source).isEqualTo(MemberSource.BOTH);
    }

    @Test
    void removingTheDirectSourceOfABothMemberLeavesTheGroupSource() {
        Team payments = team("Payments");
        teamService.linkGroups(payments.getId(), List.of("pay-devs"));
        knownUsers.signedIn("alice", "Alice");
        teamService.addMember(payments.getId(), "alice");
        sync.sync("alice", Set.of("pay-devs"), false);

        teamService.removeMember(payments.getId(), "alice");

        assertThat(membersOf(payments)).singleElement().extracting(MemberView::source).isEqualTo(MemberSource.GROUP);
    }

    @Test
    void ldapGroupsMatchIgnoringCaseButOidcGroupsMatchExactly() {
        Team payments = team("Payments");
        teamService.linkGroups(payments.getId(), List.of("Pay-Devs"));

        login("ldap-user", Set.of("PAY-DEVS"), true);
        login("oidc-user", Set.of("PAY-DEVS"), false);

        assertThat(membersOf(payments)).extracting(MemberView::userId).containsExactly("ldap-user");
    }

    @Test
    void aGroupRemovalOnlyTakesEffectAtTheNextLogin() {
        Team payments = team("Payments");
        teamService.linkGroups(payments.getId(), List.of("pay-devs"));
        login("alice", Set.of("pay-devs"), false);

        teamService.linkGroups(payments.getId(), List.of());

        assertThat(membersOf(payments)).hasSize(1);
        login("alice", Set.of("pay-devs"), false);
        assertThat(membersOf(payments)).isEmpty();
    }

    @Test
    void deletedTeamsAreNotJoinedAtLogin() {
        Team payments = team("Payments");
        teamService.linkGroups(payments.getId(), List.of("pay-devs"));
        teamService.delete(payments.getId());

        login("alice", Set.of("pay-devs"), false);

        assertThat(memberRepository.findByUserId("alice")).isEmpty();
    }

    private static org.springframework.security.core.Authentication authentication(String name) {
        return new org.springframework.security.authentication.TestingAuthenticationToken(name, "n/a", "ROLE_USER");
    }
}
