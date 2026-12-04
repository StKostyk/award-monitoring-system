package ua.edu.chnu.awards.analytics.dto;

import ua.edu.chnu.awards.organization.dto.OrganizationRef;

/**
 * A department of a faculty, or a faculty or college of the university, that stands out by a statistical rule.
 *
 * @param type      the rule
 * @param unit      the unit
 * @param current   counted awards in the period
 * @param previous  counted awards in the previous period
 * @param pValue    the p-value the highlight rests on, for a growth, a decline or above average; null otherwise
 * @param posterior the posterior probability that the unit's rate is below three quarters of the level's, for below
 *                  average; null otherwise
 */
public record UnitHighlight(Type type, OrganizationRef unit, long current, long previous, Double pValue,
                            Double posterior) {

    /**
     * The rules, gaps first.
     */
    public enum Type {
        /** No counted award in the period. */
        NO_AWARDS,
        /**
         * Fewer awards than in the previous period by the exact conditional test, kept by the Benjamini-Hochberg
         * procedure at q = 0.10 across the units of the level.
         */
        DECLINE,
        /**
         * Posterior probability of at least 0.9 that the rate is below three quarters of the level's
         * (empirical-Bayes gamma-Poisson model), with at least the minimum group of members.
         */
        BELOW_AVERAGE,
        /** More awards than in the previous period, by the same test and procedure as a decline. */
        GROWTH,
        /**
         * More awards than the upper 99.8 % funnel limit of the level (negative-binomial quantile), with at least
         * the minimum group of members.
         */
        ABOVE_AVERAGE
    }
}
