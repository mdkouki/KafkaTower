package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.KnownUser;
import com.lynra.kafkatower.ownership.service.KnownUserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.TestingAuthenticationToken;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class KnownUserServiceTest extends OwnershipDbTest {

    @Autowired
    private KnownUserService knownUsers;

    @Test
    void eachLoginUpsertsTheUserWithTheCurrentDisplayNameAndLoginTime() {
        knownUsers.signedIn("sub-1", "Alice");
        clock.advance(Duration.ofHours(2));
        knownUsers.signedIn("sub-1", "Alice Renamed");

        KnownUser stored = userRepository.findById("sub-1").orElseThrow();

        assertThat(userRepository.count()).isEqualTo(1);
        assertThat(stored.getDisplayName()).isEqualTo("Alice Renamed");
        assertThat(stored.getLastLogin()).isEqualTo(clock.instant());
    }

    @Test
    void thePickerFindsUsersByDisplayNameOrIdIgnoringCaseAndNeverThoseWhoDidNotLogIn() {
        knownUsers.signedIn("u-100", "Alice Anderson");
        knownUsers.signedIn("bob", "Robert Brown");

        assertThat(knownUsers.search("anders")).extracting(KnownUser::getId).containsExactly("u-100");
        assertThat(knownUsers.search("U-1")).extracting(KnownUser::getId).containsExactly("u-100");
        assertThat(knownUsers.search("")).hasSize(2);
        assertThat(knownUsers.search(null)).hasSize(2);
        assertThat(knownUsers.search("never-logged-in")).isEmpty();
    }

    @Test
    void theViewerIsResolvedWithDisplayNameAdminFlagAndOnlyActiveTeams() {
        var payments = team("Payments");
        var gone = team("Gone");
        memberOf("alice", payments, gone);
        teamService.delete(gone.getId());

        Viewer user = viewerResolver.resolve(new TestingAuthenticationToken("alice", "x", "ROLE_USER"));
        Viewer admin = viewerResolver.resolve(new TestingAuthenticationToken("root", "x", "ROLE_ADMIN"));

        assertThat(user.displayName()).isEqualTo("User alice");
        assertThat(user.admin()).isFalse();
        assertThat(user.teamIds()).containsExactly(payments.getId());
        assertThat(admin.admin()).isTrue();
        assertThat(admin.displayName()).isEqualTo("root");
        assertThat(admin.teamIds()).isEmpty();
    }

    @Test
    void theLookupFindsTheTopicsOfAnActiveTeamByNameIgnoringCase() {
        var payments = team("Payments");
        owns(payments, "a");
        registry.assign(new TopicKey("other", "b"), payments.getId());

        assertThat(lookup.topicsOwnedByTeamNamed("payments")).extracting(o -> o.topic().topic()).containsExactly("b", "a");
        assertThat(lookup.topicsOwnedByTeamNamed("PAYMENTS", CLUSTER)).extracting(o -> o.topic().topic()).containsExactly("a");
        assertThat(lookup.topicsOwnedByTeamNamed("nobody")).isEmpty();
        assertThat(lookup.topicsOwnedByTeamNamed("nobody", CLUSTER)).isEmpty();
    }
}
