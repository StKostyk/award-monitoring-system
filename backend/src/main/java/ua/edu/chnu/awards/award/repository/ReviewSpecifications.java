package ua.edu.chnu.awards.award.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import ua.edu.chnu.awards.award.dto.ReviewQuery;
import ua.edu.chnu.awards.award.entity.ApprovalLevel;
import ua.edu.chnu.awards.award.entity.AwardRequest;
import ua.edu.chnu.awards.award.entity.DocumentCheckStatus;
import ua.edu.chnu.awards.award.entity.RequestStatus;

/**
 * Query parts of the reviewer queue and of its in-rework tab.
 */
@Component
public class ReviewSpecifications {

    private static final Set<RequestStatus> OPEN = EnumSet.of(RequestStatus.SUBMITTED, RequestStatus.IN_REVIEW,
        RequestStatus.ESCALATED);
    private static final String AWARD = "award";
    private static final String OWNER = "owner";
    private static final String SUBMITTER = "submitter";
    private static final String ID = "id";
    private static final String DOCUMENT_CHECK = "documentCheck";
    private static final int MATCHES_RANK = 3;

    /**
     * Open requests inside one of the reaches, neither owned nor submitted by the caller, matching the filters.
     *
     * @param callerId      the reviewer
     * @param reaches       where the caller reviews; at least one
     * @param query         the filters
     * @param organizations the organisations of the {@code organizationId} filter, null without it
     * @param now           the current time, for the overdue filter
     * @param errorSteps    where the steps of the estimated document error start, highest error first, for the check
     *                      order; empty to order {@code CHECK} awards by their lowest field probability
     * @return specification
     */
    public Specification<AwardRequest> queue(long callerId, List<Reach> reaches, ReviewQuery query,
                                             Set<Long> organizations, Instant now, List<BigDecimal> errorSteps) {
        return (root, criteria, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(root.get("status").in(OPEN));
            predicates.add(builder.notEqual(owner(root), callerId));
            predicates.add(builder.notEqual(root.get(SUBMITTER).get(ID), callerId));
            predicates.add(builder.or(reaches.stream().map(reach -> reach(root, builder, reach))
                .toArray(Predicate[]::new)));
            if (organizations != null) {
                predicates.add(organization(root).in(organizations));
            }
            if (query.assigned() != null) {
                predicates.add(assigned(root, builder, query.assigned(), callerId));
            }
            if (query.overdue()) {
                predicates.add(builder.lessThan(root.get("deadline"), now));
            }
            if (query.noticed()) {
                predicates.add(builder.isNotNull(root.get("overdueNoticedAt")));
            }
            if (query.check() != null) {
                predicates.add(check(root, builder, query.check()));
            }
            if (query.order() == ReviewQuery.Order.CHECK && !Long.class.equals(criteria.getResultType())) {
                criteria.orderBy(checkOrder(root, builder, errorSteps));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }

    /**
     * Requests sent back for rework inside one of the reaches and not submitted again, neither owned nor submitted
     * by the caller.
     *
     * @param callerId      the reviewer
     * @param reaches       where the caller reviews; at least one
     * @param organizations the organisations of the {@code organizationId} filter, null without it
     * @return specification
     */
    public Specification<AwardRequest> returned(long callerId, List<Reach> reaches, Set<Long> organizations) {
        return (root, criteria, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.equal(root.get("status"), RequestStatus.RETURNED));
            predicates.add(builder.notEqual(owner(root), callerId));
            predicates.add(builder.notEqual(root.get(SUBMITTER).get(ID), callerId));
            predicates.add(builder.or(reaches.stream().map(reach -> reach(root, builder, reach))
                .toArray(Predicate[]::new)));
            if (organizations != null) {
                predicates.add(organization(root).in(organizations));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static Predicate reach(Root<AwardRequest> root, CriteriaBuilder builder, Reach reach) {
        List<Predicate> parts = new ArrayList<>();
        parts.add(builder.equal(root.get("currentLevel"), reach.level()));
        parts.add(organization(root).in(reach.organizationIds()));
        if (reach.delegatorId() != null) {
            parts.add(builder.notEqual(owner(root), reach.delegatorId()));
            parts.add(builder.notEqual(root.get(SUBMITTER).get(ID), reach.delegatorId()));
        }
        return builder.and(parts.toArray(Predicate[]::new));
    }

    private static Path<Long> owner(Root<AwardRequest> root) {
        return root.get(AWARD).get(OWNER).get(ID);
    }

    private static Path<Long> organization(Root<AwardRequest> root) {
        return root.get(AWARD).get("organization").get(ID);
    }

    private static Predicate check(Root<AwardRequest> root, CriteriaBuilder builder, ReviewQuery.CheckFilter check) {
        Path<DocumentCheckStatus> status = root.get(AWARD).get(DOCUMENT_CHECK);
        return check == ReviewQuery.CheckFilter.NONE ? builder.isNull(status)
            : builder.equal(status, DocumentCheckStatus.valueOf(check.name()));
    }

    private static List<Order> checkOrder(Root<AwardRequest> root, CriteriaBuilder builder,
                                          List<BigDecimal> errorSteps) {
        Path<DocumentCheckStatus> status = root.get(AWARD).get(DOCUMENT_CHECK);
        Expression<Integer> rank = builder.<Integer>selectCase()
            .when(builder.equal(status, DocumentCheckStatus.CHECK), 0)
            .when(builder.equal(status, DocumentCheckStatus.PENDING), 1)
            .when(builder.isNull(status), 2)
            .otherwise(MATCHES_RANK);
        Expression<BigDecimal> confidence = builder.coalesce(root.get(AWARD).<BigDecimal>get("documentConfidence"),
            BigDecimal.ZERO);
        Predicate checked = builder.equal(status, DocumentCheckStatus.CHECK);
        List<Order> orders = new ArrayList<>();
        orders.add(builder.asc(rank));
        if (errorSteps.isEmpty()) {
            orders.add(builder.asc(builder.<BigDecimal>selectCase().when(checked, confidence)
                .otherwise(BigDecimal.ZERO)));
        } else if (errorSteps.size() > 1) {
            orders.add(builder.asc(builder.<Integer>selectCase().when(checked, step(builder, confidence, errorSteps))
                .otherwise(0)));
        }
        orders.add(builder.asc(root.get("deadline")));
        orders.add(builder.asc(root.get(ID)));
        return orders;
    }

    private static Expression<Integer> step(CriteriaBuilder builder, Expression<BigDecimal> confidence,
                                            List<BigDecimal> errorSteps) {
        Expression<Integer> step = builder.literal(0);
        for (int i = 1; i < errorSteps.size(); i++) {
            step = builder.<Integer>selectCase().when(builder.greaterThanOrEqualTo(confidence, errorSteps.get(i)), i)
                .otherwise(step);
        }
        return step;
    }

    private static Predicate assigned(Root<AwardRequest> root, CriteriaBuilder builder,
                                      ReviewQuery.Assignment assigned, long callerId) {
        Path<Object> reviewer = root.get("currentReviewer");
        return switch (assigned) {
            case ME -> builder.equal(reviewer.get(ID), callerId);
            case UNASSIGNED -> builder.isNull(reviewer);
            case OTHERS -> builder.and(builder.isNotNull(reviewer), builder.notEqual(reviewer.get(ID), callerId));
        };
    }

    /**
     * Requests of one level in a set of organisations.
     *
     * @param level           the level the requests wait at
     * @param organizationIds the organisations of the scope
     * @param delegatorId     who lent the role, whose own awards and submissions are left out; null for an own
     *                        role
     */
    public record Reach(ApprovalLevel level, Set<Long> organizationIds, Long delegatorId) {

        /**
         * Keeps a copy of the organisations.
         */
        public Reach {
            organizationIds = Set.copyOf(organizationIds);
        }
    }
}
