package ua.edu.chnu.awards.analytics.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import ua.edu.chnu.awards.organization.dto.OrganizationRef;

/**
 * A child department of a faculty, or the faculty level itself.
 *
 * @param unit              the department, or the faculty for the faculty level
 * @param facultyLevel      whether the row holds what was submitted at faculty level
 * @param active            whether the unit is active
 * @param members           active accounts of the row
 * @param approved          counted awards, compared with the previous period
 * @param awardedPeople     distinct owners of counted personal awards in the period
 * @param perHundredMembers counted awards per 100 members, one decimal; null without members
 * @param estimatedPerHundred the empirical-Bayes posterior mean of the rate per 100 members, one decimal, which
 *                          orders the ranking; null without members and for the level row
 * @param verified          counted awards with a verification badge in the period
 * @param byYear            counted awards per year of the period, zeros included
 * @param lastReminderAt    the department's last reminder within the reminder interval; null for none and for
 *                          a faculty level
 */
public record UnitComparisonRow(OrganizationRef unit, boolean facultyLevel, boolean active, long members,
                                Figure approved, long awardedPeople, BigDecimal perHundredMembers,
                                BigDecimal estimatedPerHundred, long verified, List<Long> byYear,
                                Instant lastReminderAt) {
    /**
     * Copies the series.
     *
     * @param unit                the department, or the faculty
     * @param facultyLevel        whether the row is the faculty level
     * @param active              whether the unit is active
     * @param members             active accounts of the row
     * @param approved            counted awards
     * @param awardedPeople       distinct owners of counted personal awards
     * @param perHundredMembers   counted awards per 100 members
     * @param estimatedPerHundred the posterior mean per 100 members
     * @param verified            counted awards with a verification badge
     * @param byYear              counted awards per year of the period
     * @param lastReminderAt      the last reminder within the interval
     */
    public UnitComparisonRow {
        byYear = List.copyOf(byYear);
    }

    /**
     * The same row with the time of the department's last reminder.
     *
     * @param sentAt the last reminder, or null
     * @return the row
     */
    public UnitComparisonRow withLastReminderAt(Instant sentAt) {
        return new UnitComparisonRow(unit, facultyLevel, active, members, approved, awardedPeople, perHundredMembers,
            estimatedPerHundred, verified, byYear, sentAt);
    }

    /**
     * The same row with the posterior mean of its rate.
     *
     * @param estimate the posterior mean per 100 members, or null
     * @return the row
     */
    public UnitComparisonRow withEstimatedPerHundred(BigDecimal estimate) {
        return new UnitComparisonRow(unit, facultyLevel, active, members, approved, awardedPeople, perHundredMembers,
            estimate, verified, byYear, lastReminderAt);
    }
}
