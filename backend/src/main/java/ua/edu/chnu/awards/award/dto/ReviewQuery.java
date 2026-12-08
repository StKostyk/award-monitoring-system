package ua.edu.chnu.awards.award.dto;

import ua.edu.chnu.awards.award.entity.ApprovalLevel;

/**
 * Filters and order of the reviewer queue.
 *
 * @param assigned       who holds the requests; null for everybody
 * @param level          the level the requests wait at; null for the caller's own levels
 * @param organizationId a faculty or department inside the caller's scopes, with its sub-units
 * @param overdue        true for overdue requests only
 * @param noticed        true for requests whose missed deadline the next level was told about only
 * @param check          the document check of the awards; null for every award
 * @param order          the order; null for the deadline
 */
public record ReviewQuery(Assignment assigned, ApprovalLevel level, Long organizationId, boolean overdue,
                          boolean noticed, CheckFilter check, Order order) {

    /**
     * The filters without a document check filter, in deadline order.
     *
     * @param assigned       who holds the requests
     * @param level          the level the requests wait at
     * @param organizationId a faculty or department
     * @param overdue        overdue requests only
     * @param noticed        noticed requests only
     */
    public ReviewQuery(Assignment assigned, ApprovalLevel level, Long organizationId, boolean overdue,
                       boolean noticed) {
        this(assigned, level, organizationId, overdue, noticed, null, null);
    }

    /**
     * Who holds a request.
     */
    public enum Assignment {
        ME,
        UNASSIGNED,
        OTHERS
    }

    /**
     * The document check of an award; {@code NONE} for an award without a certificate or diploma.
     */
    public enum CheckFilter {
        MATCHES,
        CHECK,
        PENDING,
        NONE
    }

    /**
     * The order of the queue.
     */
    public enum Order {
        /** Earliest deadline first. */
        DEADLINE,
        /**
         * {@code CHECK} by the estimated document error of its confidence, highest first and one estimate step by
         * deadline, then {@code PENDING}, none and {@code MATCHES}, each by deadline.
         */
        CHECK
    }
}
