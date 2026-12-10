package ua.edu.chnu.awards.analytics.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * A count in the period and in the compared years (by default the previous period of the same length).
 *
 * @param current      count in the period
 * @param previous     count in the compared years
 * @param delta        current minus previous
 * @param deltaPercent the change in percent of the compared count, one decimal; for periods of different lengths the
 *                     change of the per-year rate; null when the compared count is 0
 */
public record Figure(long current, long previous, long delta, BigDecimal deltaPercent) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /**
     * Derives the delta of two counts.
     *
     * @param current  count in the period
     * @param previous count in the previous period
     * @return the figure
     */
    public static Figure of(long current, long previous) {
        return of(current, previous, 1, 1);
    }

    /**
     * Derives the delta of two counts over periods that may differ in length: the delta is measured against the
     * compared count scaled to the period's length and the percent compares the per-year rates, which for equal
     * lengths is the change of the counts.
     *
     * @param current       count in the period
     * @param previous      count in the compared years
     * @param currentYears  calendar years of the period
     * @param previousYears calendar years of the compared years
     * @return the figure
     */
    public static Figure of(long current, long previous, int currentYears, int previousYears) {
        BigDecimal percent = null;
        if (previous != 0) {
            BigDecimal now = BigDecimal.valueOf(current).multiply(BigDecimal.valueOf(previousYears));
            BigDecimal before = BigDecimal.valueOf(previous).multiply(BigDecimal.valueOf(currentYears));
            percent = now.subtract(before).multiply(HUNDRED).divide(before, 1, RoundingMode.HALF_UP);
        }
        long expected = currentYears == previousYears
            ? previous
            : Math.round((double) previous * currentYears / previousYears);
        return new Figure(current, previous, current - expected, percent);
    }
}
