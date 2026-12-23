package com.lynra.kafkatower.ownership.web;

import com.lynra.kafkatower.ownership.OwnershipLookup;
import com.lynra.kafkatower.ownership.TeamRef;
import com.lynra.kafkatower.ownership.TopicKey;
import com.lynra.kafkatower.ownership.TopicOwnership;
import com.lynra.kafkatower.ownership.Viewer;
import com.lynra.kafkatower.ownership.domain.DecisionKind;
import com.lynra.kafkatower.ownership.domain.RequestType;
import com.lynra.kafkatower.ownership.service.AdminOwnershipService;
import com.lynra.kafkatower.ownership.service.ArchiveFilter;
import com.lynra.kafkatower.ownership.service.ArchiveService;
import com.lynra.kafkatower.ownership.service.BatchDecisionService;
import com.lynra.kafkatower.ownership.service.CreateRequestCommand;
import com.lynra.kafkatower.ownership.service.KnownUserService;
import com.lynra.kafkatower.ownership.service.TopicOwnershipHistory;
import com.lynra.kafkatower.ownership.service.RequestCreationService;
import com.lynra.kafkatower.ownership.service.RequestDecisionService;
import com.lynra.kafkatower.ownership.service.RequestQueryService;
import com.lynra.kafkatower.ownership.service.TeamService;
import com.lynra.kafkatower.ownership.service.TopicSelection;
import com.lynra.kafkatower.ownership.service.ViewerResolver;
import com.lynra.kafkatower.ownership.domain.KnownUser;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.view.OwnerView;
import com.lynra.kafkatower.ownership.view.RequestCounters;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OwnershipControllersTest {

    private final ViewerResolver viewers = mock(ViewerResolver.class);
    private final TeamService teams = mock(TeamService.class);
    private final RequestQueryService queries = mock(RequestQueryService.class);
    private final RequestCreationService creation = mock(RequestCreationService.class);
    private final RequestDecisionService decisions = mock(RequestDecisionService.class);
    private final BatchDecisionService batches = mock(BatchDecisionService.class);
    private final AdminOwnershipService direct = mock(AdminOwnershipService.class);
    private final TopicOwnershipHistory history = mock(TopicOwnershipHistory.class);
    private final ArchiveService archive = mock(ArchiveService.class);
    private final KnownUserService knownUsers = mock(KnownUserService.class);
    private final OwnershipLookup lookup = mock(OwnershipLookup.class);

    private final Authentication auth = new TestingAuthenticationToken("alice", "x", "ROLE_USER");
    private final Viewer viewer = new Viewer("alice", "Alice", false, Set.of(1L));

    private OwnershipController user;
    private OwnershipAdminController admin;
    private TeamAdminController teamAdmin;

    @BeforeEach
    void controllers() {
        when(viewers.resolve(auth)).thenReturn(viewer);
        user = new OwnershipController(viewers, teams, queries, creation, decisions, batches);
        admin = new OwnershipAdminController(viewers, queries, decisions, batches, direct, history);
        teamAdmin = new TeamAdminController(teams, knownUsers);
    }

    @Test
    void creatingARequestPassesTheCommandAndReturnsTheIds() {
        OwnershipRequest created = mock(OwnershipRequest.class);
        when(created.getId()).thenReturn(7L);
        when(creation.create(eq(viewer), any())).thenReturn(List.of(created));

        List<Long> ids = user.create(auth, new RequestBodies.CreateRequest(RequestType.HANDOVER, 1, 2L,
                new RequestBodies.Selection("prod", List.of("t"), null), "because"));

        assertThat(ids).containsExactly(7L);
        ArgumentCaptor<CreateRequestCommand> command = ArgumentCaptor.forClass(CreateRequestCommand.class);
        verify(creation).create(eq(viewer), command.capture());
        assertThat(command.getValue()).isEqualTo(new CreateRequestCommand(RequestType.HANDOVER, 1, 2L,
                new TopicSelection("prod", List.of("t"), null), "because"));
    }

    @Test
    void usersDecideWithdrawAndReadAsTheResolvedViewer() {
        when(queries.counters(viewer)).thenReturn(new RequestCounters(0, 2));

        user.decide(auth, 5, new RequestBodies.Decision(DecisionKind.REJECT, "no"));
        user.withdraw(auth, 5, null);
        user.decideBatch(auth, "b1", new RequestBodies.Decision(DecisionKind.APPROVE, null));
        user.pending(auth, true);
        user.detail(auth, 5);
        user.myTeams(auth);
        user.owners(auth, "prod", 3L, true);

        assertThat(user.counters(auth)).isEqualTo(new RequestCounters(0, 2));
        verify(decisions).decideAsCounterparty(viewer, 5, DecisionKind.REJECT, "no");
        verify(decisions).withdraw(viewer, 5, null);
        verify(batches).decideAllAsCounterparty(viewer, "b1", DecisionKind.APPROVE, null);
        verify(queries).pending(viewer, true);
        verify(queries).detail(viewer, 5);
        verify(teams).of(viewer);
        verify(queries).owners(viewer, "prod", 3L, true);
    }

    @Test
    void theOwnerOfATopicIsReturnedOrNotFound() {
        OwnerView owner = new OwnerView("prod", "t", 1, "Payments", Instant.EPOCH);
        when(queries.ownerOf(new TopicKey("prod", "t"))).thenReturn(Optional.of(owner));
        when(queries.ownerOf(new TopicKey("prod", "free"))).thenReturn(Optional.empty());

        assertThat(user.ownerOfTopic("prod", "t")).isEqualTo(owner);
        assertThatThrownBy(() -> user.ownerOfTopic("prod", "free")).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void teamOptionsAreOfferedToEveryone() {
        user.teamOptions(true);

        verify(teams).options(true);
    }

    @Test
    void adminDecisionsDelegateWithTheAdminViewer() {
        Viewer root = new Viewer("root", "Root", true, Set.of());
        Authentication adminAuth = new TestingAuthenticationToken("root", "x", "ROLE_ADMIN");
        when(viewers.resolve(adminAuth)).thenReturn(root);

        admin.decide(adminAuth, 4, new RequestBodies.Decision(DecisionKind.APPROVE, "ok"));
        admin.decide(adminAuth, 5, new RequestBodies.Decision(DecisionKind.APPROVE, null));
        admin.decide(adminAuth, 6, new RequestBodies.Decision(DecisionKind.REJECT, "no"));
        admin.decideBatch(adminAuth, "b", new RequestBodies.Decision(DecisionKind.APPROVE, null));
        admin.decideBatch(adminAuth, "b", new RequestBodies.Decision(DecisionKind.REJECT, "no"));
        admin.competitors(adminAuth, 4);
        admin.assign(adminAuth, new RequestBodies.Assign(new RequestBodies.Selection("prod", List.of("t"), null), 9, "c"));
        admin.clear(adminAuth, new RequestBodies.Clear(new RequestBodies.Selection("prod", List.of("t"), null), null));
        admin.purge(adminAuth, "prod", "t", new RequestBodies.Comment("gone"));
        admin.history("prod", "t");
        admin.owners("prod");

        verify(decisions).approve(root, 4, "ok");
        verify(decisions).approve(root, 5, null);
        verify(decisions).reject(root, 6, "no");
        verify(batches).approveAll(root, "b", null);
        verify(batches).rejectAll(root, "b", "no");
        verify(queries).competitorsOf(root, 4);
        verify(direct).assign(root, new TopicSelection("prod", List.of("t"), null), 9, "c");
        verify(direct).clear(root, new TopicSelection("prod", List.of("t"), null), null);
        verify(direct).purge(root, new TopicKey("prod", "t"), "gone");
        verify(history).historyOf(new TopicKey("prod", "t"));
        verify(direct).ownersIn("prod");
    }

    @Test
    void teamManagementDelegatesToTheTeamService() {
        teamAdmin.teams();
        teamAdmin.create(new RequestBodies.TeamName("Payments"));
        teamAdmin.rename(1, new RequestBodies.TeamName("Billing"));
        teamAdmin.delete(1);
        teamAdmin.linkGroups(1, new RequestBodies.Groups(null));
        teamAdmin.linkGroups(1, new RequestBodies.Groups(List.of("g")));
        teamAdmin.addMember(1, new RequestBodies.Member("alice"));
        teamAdmin.removeMember(1, "alice");
        when(knownUsers.search("ali")).thenReturn(List.of(new KnownUser("alice", "Alice", Instant.EPOCH)));

        assertThat(teamAdmin.users("ali")).containsExactly(new TeamAdminController.UserHit("alice", "Alice"));
        verify(teams).create("Payments");
        verify(teams).rename(1, "Billing");
        verify(teams).delete(1);
        verify(teams).linkGroups(1, List.of());
        verify(teams).linkGroups(1, List.of("g"));
        verify(teams).addMember(1, "alice");
        verify(teams).removeMember(1, "alice");
    }

    @Test
    void theArchiveFilterTurnsInclusiveDaysIntoUtcInstants() {
        var filters = new ArchiveController.ArchiveQueryParameters();
        filters.setFrom(LocalDate.parse("2026-03-01"));
        filters.setTo(LocalDate.parse("2026-03-02"));
        filters.setTopic("orders");
        filters.setCluster("prod");
        filters.setRequester("alice");
        filters.setRequestingTeamId(1L);
        filters.setOwningTeamId(2L);
        filters.setNoOwningTeam(false);
        filters.setByRequestDate(true);

        ArchiveFilter filter = filters.toFilter();

        assertThat(filter.from()).isEqualTo(Instant.parse("2026-03-01T00:00:00Z"));
        assertThat(filter.until()).isEqualTo(Instant.parse("2026-03-03T00:00:00Z"));
        assertThat(filter.byRequestDate()).isTrue();
        assertThat(filter.topic()).isEqualTo("orders");
        assertThat(new ArchiveController.ArchiveQueryParameters().toFilter()).isEqualTo(ArchiveFilter.none());
    }

    @Test
    void theArchiveExportIsACsvAttachment() {
        when(archive.exportCsv(any(), any())).thenReturn("id\r\n1\r\n");
        ArchiveController controller = new ArchiveController(viewers, archive);

        ResponseEntity<byte[]> response = controller.export(auth, new ArchiveController.ArchiveQueryParameters());

        assertThat(response.getHeaders().getContentType().toString()).startsWith("text/csv");
        assertThat(response.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION)).contains("attachment");
        assertThat(new String(response.getBody())).isEqualTo("id\r\n1\r\n");
        controller.search(auth, new ArchiveController.ArchiveQueryParameters(), 2, 10);
        verify(archive).search(viewer, ArchiveFilter.none(), 2, 10);
    }

    @Test
    void theApiLookupReturnsTheOwnerAndTheTopicsOfATeamAndNothingElse() {
        TopicOwnership owned = new TopicOwnership(new TopicKey("prod", "t"), new TeamRef(1, "Payments"), Instant.EPOCH);
        when(lookup.ownerOf(new TopicKey("prod", "t"))).thenReturn(Optional.of(owned));
        when(lookup.topicsOwnedByTeamNamed("Payments")).thenReturn(List.of(owned));
        when(lookup.topicsOwnedByTeamNamed("Payments", "prod")).thenReturn(List.of(owned));
        OwnershipLookupController controller = new OwnershipLookupController(lookup);

        assertThat(controller.ownerOfTopic("prod", "t")).isEqualTo(owned);
        assertThat(controller.topicsOfTeam("Payments", null)).containsExactly(owned);
        assertThat(controller.topicsOfTeam("Payments", "prod")).containsExactly(owned);
        assertThatThrownBy(() -> controller.ownerOfTopic("prod", "free")).isInstanceOf(ResponseStatusException.class);
        assertThat(OwnershipLookupController.class.getDeclaredMethods()).filteredOn(m -> java.lang.reflect.Modifier.isPublic(m.getModifiers()))
                .hasSize(2);
    }
}
