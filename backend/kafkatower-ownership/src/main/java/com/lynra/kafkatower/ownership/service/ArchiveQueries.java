package com.lynra.kafkatower.ownership.service;

import com.lynra.kafkatower.config.ConditionalOnTopicOwnershipEnabled;
import com.lynra.kafkatower.ownership.domain.OwnershipRequest;
import com.lynra.kafkatower.ownership.domain.RequestOutcome;
import com.lynra.kafkatower.ownership.domain.RequestState;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** The archive search: treated requests matching the filters, newest decision first. Read-only. */
@Component
@ConditionalOnTopicOwnershipEnabled
public class ArchiveQueries {

    private final EntityManager entityManager;

    public ArchiveQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** @param scopeTeamIds when not null, only requests where one of these teams takes part */
    public List<RequestOutcome> search(ArchiveFilter filter, Collection<Long> scopeTeamIds, int offset, int limit) {
        CriteriaBuilder criteriaBuilder = entityManager.getCriteriaBuilder();
        CriteriaQuery<RequestOutcome> query = criteriaBuilder.createQuery(RequestOutcome.class);
        Root<RequestOutcome> outcome = query.from(RequestOutcome.class);
        Join<RequestOutcome, OwnershipRequest> request = outcome.join("request");
        query.select(outcome).where(predicates(criteriaBuilder, outcome, request, filter, scopeTeamIds))
                .orderBy(criteriaBuilder.desc(outcome.get("decidedAt")), criteriaBuilder.desc(outcome.get("id")));
        return entityManager.createQuery(query).setFirstResult(offset).setMaxResults(limit).getResultList();
    }

    public long count(ArchiveFilter filter, Collection<Long> scopeTeamIds) {
        CriteriaBuilder criteriaBuilder = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> query = criteriaBuilder.createQuery(Long.class);
        Root<RequestOutcome> outcome = query.from(RequestOutcome.class);
        Join<RequestOutcome, OwnershipRequest> request = outcome.join("request");
        query.select(criteriaBuilder.count(outcome)).where(predicates(criteriaBuilder, outcome, request, filter, scopeTeamIds));
        return entityManager.createQuery(query).getSingleResult();
    }

    private static Predicate[] predicates(CriteriaBuilder criteriaBuilder, Root<RequestOutcome> outcome,
                                          Join<RequestOutcome, OwnershipRequest> request, ArchiveFilter filter,
                                          Collection<Long> scopeTeamIds) {
        List<Predicate> conditions = new ArrayList<>();
        conditions.add(outcome.get("state").in(treatedStates(filter)));
        if (scopeTeamIds != null) {
            conditions.add(scopeTeamIds.isEmpty() ? criteriaBuilder.disjunction()
                    : criteriaBuilder.or(request.get("initiatorTeamId").in(scopeTeamIds), request.get("counterpartyTeamId").in(scopeTeamIds)));
        }
        if (StringUtils.hasText(filter.topic())) {
            conditions.add(criteriaBuilder.like(criteriaBuilder.lower(request.get("topic")), "%" + escapeLike(filter.topic().trim().toLowerCase(Locale.ROOT)) + "%", '\\'));
        }
        if (StringUtils.hasText(filter.cluster())) {
            conditions.add(criteriaBuilder.equal(request.get("cluster"), filter.cluster()));
        }
        if (StringUtils.hasText(filter.requester())) {
            String likePattern = "%" + escapeLike(filter.requester().trim().toLowerCase(Locale.ROOT)) + "%";
            conditions.add(criteriaBuilder.or(criteriaBuilder.like(criteriaBuilder.lower(request.get("requesterName")), likePattern, '\\'),
                    criteriaBuilder.like(criteriaBuilder.lower(request.get("requesterId")), likePattern, '\\')));
        }
        if (filter.requestingTeamId() != null) {
            conditions.add(criteriaBuilder.equal(request.get("initiatorTeamId"), filter.requestingTeamId()));
        }
        if (filter.noOwningTeam()) {
            conditions.add(criteriaBuilder.isNull(request.get("ownerTeamId")));
        } else if (filter.owningTeamId() != null) {
            conditions.add(criteriaBuilder.equal(request.get("ownerTeamId"), filter.owningTeamId()));
        }
        if (filter.type() != null) {
            conditions.add(criteriaBuilder.equal(request.get("type"), filter.type()));
        }
        var date = filter.byRequestDate() ? request.<java.time.Instant>get("createdAt") : outcome.<java.time.Instant>get("decidedAt");
        if (filter.from() != null) {
            conditions.add(criteriaBuilder.greaterThanOrEqualTo(date, filter.from()));
        }
        if (filter.until() != null) {
            conditions.add(criteriaBuilder.lessThan(date, filter.until()));
        }
        return conditions.toArray(Predicate[]::new);
    }

    private static List<RequestState> treatedStates(ArchiveFilter filter) {
        return filter.outcome() != null && filter.outcome().isArchived() ? List.of(filter.outcome())
                : List.of(RequestState.APPROVED, RequestState.REJECTED, RequestState.WITHDRAWN, RequestState.SUPERSEDED);
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
