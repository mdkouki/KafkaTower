package com.lynra.kafkatower.ownership;

import com.lynra.kafkatower.ownership.domain.AppendOnlyRepository;
import com.lynra.kafkatower.ownership.domain.CounterpartyDecision;
import com.lynra.kafkatower.ownership.domain.CounterpartyDecisionRepository;
import com.lynra.kafkatower.ownership.domain.OwnershipEvent;
import com.lynra.kafkatower.ownership.domain.OwnershipEventRepository;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.OwnershipRequestRepository;
import com.lynra.kafkatower.ownership.domain.RequestOutcome;
import com.lynra.kafkatower.ownership.domain.RequestOutcomeRepository;
import org.hibernate.annotations.Immutable;
import org.junit.jupiter.api.Test;
import org.springframework.data.repository.Repository;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** Requests, decisions, outcomes and history can only be inserted and read: no update or delete path exists. */
class AppendOnlyTest {

    private static final Pattern WRITE_VERB = Pattern.compile("^(delete|remove|update|set|flush|saveAll|merge|clear).*");

    private static final List<Class<? extends AppendOnlyRepository<?, ?>>> APPEND_ONLY_REPOSITORIES = List.of(
            OwnershipRequestRepository.class, RequestOutcomeRepository.class, CounterpartyDecisionRepository.class,
            OwnershipEventRepository.class);

    private static final List<Class<?>> APPEND_ONLY_ENTITIES = List.of(
            OwnershipRequest.class, RequestOutcome.class, CounterpartyDecision.class, OwnershipEvent.class);

    @Test
    void theRepositoriesOfAppendOnlyDataOnlyExtendTheInsertAndReadBase() {
        APPEND_ONLY_REPOSITORIES.forEach(repository -> {
            assertThat(repository.getInterfaces()).containsExactly(AppendOnlyRepository.class);
            assertThat(AppendOnlyRepository.class.getInterfaces()).containsExactly(Repository.class);
        });
    }

    @Test
    void noRepositoryOfAppendOnlyDataDeclaresAWriteOtherThanSave() {
        APPEND_ONLY_REPOSITORIES.forEach(repository -> assertThat(declaredMethodNames(repository, AppendOnlyRepository.class))
                .as(repository.getSimpleName()).noneMatch(name -> WRITE_VERB.matcher(name).matches()));
    }

    @Test
    void theBaseRepositoryOffersOnlySaveAndReads() {
        assertThat(declaredMethodNames(AppendOnlyRepository.class)).containsExactlyInAnyOrder("save", "findById", "findAllById");
    }

    @Test
    void theEntitiesAreImmutableForHibernateAndExposeNoSetters() {
        APPEND_ONLY_ENTITIES.forEach(entity -> {
            assertThat(entity.isAnnotationPresent(Immutable.class)).as(entity.getSimpleName()).isTrue();
            assertThat(Arrays.stream(entity.getMethods()).map(Method::getName)).as(entity.getSimpleName())
                    .noneMatch(name -> name.startsWith("set"));
        });
    }

    private static List<String> declaredMethodNames(Class<?> type, Class<?>... exceptDeclaredBy) {
        return Arrays.stream(type.getMethods()).filter(m -> !Arrays.asList(exceptDeclaredBy).contains(m.getDeclaringClass()))
                .map(Method::getName).toList();
    }
}
