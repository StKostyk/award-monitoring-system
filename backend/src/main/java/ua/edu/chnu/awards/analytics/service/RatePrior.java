package ua.edu.chnu.awards.analytics.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import ua.edu.chnu.awards.analytics.dto.UnitComparisonRow;

/**
 * The gamma prior of the award rates of the units of one level, fitted by the method of moments; with no spread
 * between the units beyond the Poisson noise every unit is pooled at the mean.
 *
 * @param mean     the pooled rate, awards over members
 * @param variance the variance of the true rates, never negative
 */
record RatePrior(double mean, double variance) {

    private static final double HUNDRED = 100;
    /** Above this gamma shape (mean squared over variance) the spread counts as none and every unit is pooled. */
    private static final double MAX_SHAPE = 1e6;

    /**
     * Fits the prior to the child rows with members; the level row is left out.
     *
     * @param rows the comparison rows of the level
     * @return the prior
     */
    static RatePrior of(List<UnitComparisonRow> rows) {
        List<UnitComparisonRow> units = rows.stream().filter(RatePrior::counted).toList();
        double awards = units.stream().mapToDouble(row -> row.approved().current()).sum();
        double members = units.stream().mapToDouble(UnitComparisonRow::members).sum();
        if (members == 0 || awards == 0) {
            return new RatePrior(0, 0);
        }
        double mean = awards / members;
        double spread = 0;
        double squares = 0;
        for (UnitComparisonRow unit : units) {
            double deviation = (double) unit.approved().current() / unit.members() - mean;
            spread += unit.members() * deviation * deviation;
            squares += (double) unit.members() * unit.members();
        }
        double denominator = members - squares / members;
        double variance = denominator <= 0 ? 0 : (spread - (units.size() - 1) * mean) / denominator;
        return new RatePrior(mean, variance * MAX_SHAPE <= mean * mean ? 0 : variance);
    }

    /**
     * Whether a row takes part in the fit and the ranking.
     *
     * @param row a comparison row
     * @return true for a child unit with members
     */
    static boolean counted(UnitComparisonRow row) {
        return !row.facultyLevel() && row.members() > 0;
    }

    /**
     * The posterior mean of a unit's rate, shrunk towards the pooled rate the more the fewer its members.
     *
     * @param awards  the unit's counted awards
     * @param members the unit's members
     * @return (a + awards) / (b + members), or the pooled rate without spread
     */
    double posteriorMean(long awards, long members) {
        if (variance == 0) {
            return mean;
        }
        return (shape() + awards) / (rate() + members);
    }

    /**
     * The posterior mean per 100 members, one decimal.
     *
     * @param awards  the unit's counted awards
     * @param members the unit's members
     * @return the estimate
     */
    BigDecimal perHundred(long awards, long members) {
        return BigDecimal.valueOf(posteriorMean(awards, members) * HUNDRED).setScale(1, RoundingMode.HALF_UP);
    }

    /**
     * The posterior probability that a unit's rate is below a level.
     *
     * @param level   the rate compared with
     * @param awards  the unit's counted awards
     * @param members the unit's members
     * @return P(rate below level | awards), 0 without spread between the units
     */
    double probabilityBelow(double level, long awards, long members) {
        if (variance == 0) {
            return 0;
        }
        return CountStatisticsUtils.regularizedGammaP(shape() + awards, (rate() + members) * level);
    }

    private double shape() {
        return mean * mean / variance;
    }

    private double rate() {
        return mean / variance;
    }
}
