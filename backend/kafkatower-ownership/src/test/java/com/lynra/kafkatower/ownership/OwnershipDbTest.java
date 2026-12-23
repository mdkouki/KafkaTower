package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.KnownUser;
import com.lynra.kafkatower.ownership.domain.KnownUserRepository;
import com.lynra.kafkatower.ownership.domain.Team;
import com.lynra.kafkatower.ownership.domain.TeamMember;
import com.lynra.kafkatower.ownership.domain.TeamMemberRepository;
import com.lynra.kafkatower.ownership.domain.TeamRepository;
import com.lynra.kafkatower.ownership.service.AdminOwnershipService;
import com.lynra.kafkatower.ownership.service.ArchiveQueries;
import com.lynra.kafkatower.ownership.service.ArchiveService;
import com.lynra.kafkatower.ownership.service.BatchDecisionService;
import com.lynra.kafkatower.ownership.service.InAppOwnershipNotifier;
import com.lynra.kafkatower.ownership.service.PendingTopicChecker;
import com.lynra.kafkatower.ownership.service.ReadTransaction;
import com.lynra.kafkatower.ownership.service.JpaOwnershipLookup;
import com.lynra.kafkatower.ownership.service.KnownUserService;
import com.lynra.kafkatower.ownership.service.TopicOwnershipHistory;
import com.lynra.kafkatower.ownership.service.OwnershipRegistry;
import com.lynra.kafkatower.ownership.service.PerItemTransaction;
import com.lynra.kafkatower.ownership.service.RequestCreationService;
import com.lynra.kafkatower.ownership.service.RequestDecisionService;
import com.lynra.kafkatower.ownership.service.RequestQueryService;
import com.lynra.kafkatower.ownership.service.RequestSupersession;
import com.lynra.kafkatower.ownership.service.RequestViewAssembler;
import com.lynra.kafkatower.ownership.service.TeamDirectory;
import com.lynra.kafkatower.ownership.service.TeamMembershipSync;
import com.lynra.kafkatower.ownership.service.TeamService;
import com.lynra.kafkatower.ownership.service.ViewerResolver;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

/**
 * The ownership services on a real (in-memory) database with Hibernate-created tables. Kafka is a mock
 * whose topics the test declares; every topic exists unless the test removes it.
 */
@DataJpaTest(properties = {"topic-ownership.enabled=true", "spring.flyway.enabled=false"})
@Import({OwnershipDbTest.TestBeans.class, JpaOwnershipLookup.class, OwnershipRegistry.class, TopicOwnershipHistory.class,
        RequestSupersession.class, TeamDirectory.class, TeamService.class, TeamMembershipSync.class,
        KnownUserService.class, RequestCreationService.class, RequestDecisionService.class,
        BatchDecisionService.class, PerItemTransaction.class, AdminOwnershipService.class,
        RequestViewAssembler.class, RequestQueryService.class, ReadTransaction.class, PendingTopicChecker.class, InAppOwnershipNotifier.class, ArchiveQueries.class,
        ArchiveService.class, OwnershipSettings.class, ViewerResolver.class})
public abstract class OwnershipDbTest {

    protected static final String CLUSTER = "prod";

    @org.springframework.boot.test.context.TestConfiguration
    static class TestBeans {
        @Bean
        @Primary
        MutableClock clock() {
            return new MutableClock(START);
        }
    }

    @MockitoBean
    protected TopicExistence existence;

    @Autowired
    protected MutableClock clock;
    @Autowired
    protected TeamRepository teamRepository;
    @Autowired
    protected TeamMemberRepository memberRepository;
    @Autowired
    protected KnownUserRepository userRepository;
    @Autowired
    protected TeamService teamService;
    @Autowired
    protected OwnershipRegistry registry;
    @Autowired
    protected OwnershipLookup lookup;
    @Autowired
    protected ViewerResolver viewerResolver;

    protected final Set<TopicKey> missingTopics = new HashSet<>();

    protected static final Instant START = Instant.parse("2026-03-01T10:00:00Z");

    @BeforeEach
    void everyTopicExistsExceptTheMissingOnes() {
        clock.set(START);
        when(existence.exists(any(), any())).thenAnswer(call -> !missingTopics.contains(new TopicKey(call.getArgument(0), call.getArgument(1))));
        when(existence.presence(any(), anyCollection())).thenAnswer(call -> call.<Collection<String>>getArgument(1).stream()
                .collect(Collectors.toMap(Function.identity(), name -> !missingTopics.contains(new TopicKey(call.getArgument(0), name)), (a, b) -> a)));
    }

    protected static TopicKey topic(String name) {
        return new TopicKey(CLUSTER, name);
    }

    protected Team team(String name) {
        return teamRepository.save(new Team(name, clock.instant()));
    }

    protected Viewer memberOf(String userId, Team... teams) {
        userRepository.save(new KnownUser(userId, "User " + userId, clock.instant()));
        for (Team team : teams) {
            TeamMember member = new TeamMember(team.getId(), userId);
            member.setDirect(true);
            memberRepository.save(member);
        }
        return new Viewer(userId, "User " + userId, false, Set.of(java.util.Arrays.stream(teams).map(Team::getId).toArray(Long[]::new)));
    }

    protected Viewer admin() {
        return new Viewer("root", "Root Admin", true, Set.of());
    }

    protected void owns(Team team, String topicName) {
        registry.assign(topic(topicName), team.getId());
    }
}
