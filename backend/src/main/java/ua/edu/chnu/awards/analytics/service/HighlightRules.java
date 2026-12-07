package ua.edu.chnu.awards.analytics.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

import ua.edu.chnu.awards.analytics.config.AnalyticsProperties;
import ua.edu.chnu.awards.analytics.dto.UnitComparisonRow;
import ua.edu.chnu.awards.analytics.dto.UnitHighlight;
import ua.edu.chnu.awards.analytics.dto.UnitTotals;

import lombok.RequiredArgsConstructor;

/**
 * The statistical rules naming the departments of a faculty, or the faculties and colleges of the university, that
 * stand out: a growth or a decline by the exact conditional test of the two periods, beta-binomial when the units of
 * the level are overdispersed, with the Benjamini-Hochberg procedure across the units of the level, above average
 * by the negative-binomial funnel of the level, below average by the empirical-Bayes posterior; a unit
 * without counted awards is named for that alone.
 */
@Component
@RequiredArgsConstructor
public class HighlightRules {

    /** The false discovery rate q of the growth and decline flags of one level. */
    static final double FALSE_DISCOVERY_RATE = 0.10;
    /** The upper tail beyond the 99.8 % funnel limit. */
    static final double FUNNEL_TAIL = 0.001;
    /** The posterior probability of a rate below the lagging share of the level's that names a unit below average. */
    static final double LAGGING_PROBABILITY = 0.9;
    /** The share of the level's rate a lagging unit's rate lies below. */
    static final double LAGGING_SHARE = 0.75;

    private final AnalyticsProperties properties;

    /**
     * The highlights of the child rows that have members (the departments of a faculty, or the faculties and
     * colleges of the university), with the level as the average; gaps first, in row order within a rule.
     *
     * @param rows   the comparison rows of the level
     * @param totals the level totals
     * @param share  the period's share of the time of both periods (see {@link PeriodHelper#currentShare})
     * @return the highlights
     */
    public List<UnitHighlight> of(List<UnitComparisonRow> rows, UnitTotals totals, double share) {
        List<UnitComparisonRow> units = rows.stream().filter(RatePrior::counted).toList();
        double[] pValues = CountStatisticsUtils.periodsPValues(
            units.stream().mapToLong(row -> row.approved().current()).toArray(),
            units.stream().mapToLong(row -> row.approved().previous()).toArray(), share);
        boolean[] trends = CountStatisticsUtils.benjaminiHochberg(pValues, FALSE_DISCOVERY_RATE);
        Level level = Level.of(units, totals);
        List<UnitHighlight> highlights = new ArrayList<>();
        for (int i = 0; i < units.size(); i++) {
            UnitComparisonRow row = units.get(i);
            if (row.approved().current() == 0) {
                highlights.add(highlight(UnitHighlight.Type.NO_AWARDS, row, null, null));
                continue;
            }
            int direction = CountStatisticsUtils.direction(row.approved().current(), row.approved().previous(),
                share);
            if (trends[i] && direction != 0) {
                highlights.add(highlight(direction > 0 ? UnitHighlight.Type.GROWTH : UnitHighlight.Type.DECLINE,
                    row, pValues[i], null));
            }
            if (row.members() >= properties.minGroupSize() && level.rate() > 0) {
                highlights.addAll(rates(row, level));
            }
        }
        highlights.sort(Comparator.comparing(UnitHighlight::type));
        return highlights;
    }

    private static List<UnitHighlight> rates(UnitComparisonRow row, Level level) {
        List<UnitHighlight> result = new ArrayList<>();
        long awards = row.approved().current();
        double below = level.prior().probabilityBelow(LAGGING_SHARE * level.rate(), awards, row.members());
        if (below >= LAGGING_PROBABILITY) {
            result.add(highlight(UnitHighlight.Type.BELOW_AVERAGE, row, null, below));
        }
        double tail = CountStatisticsUtils.upperTail(awards, row.members() * level.rate(), level.dispersion());
        if (tail <= FUNNEL_TAIL) {
            result.add(highlight(UnitHighlight.Type.ABOVE_AVERAGE, row, tail, null));
        }
        return result;
    }

    private static UnitHighlight highlight(UnitHighlight.Type type, UnitComparisonRow row, Double pValue,
                                           Double posterior) {
        return new UnitHighlight(type, row.unit(), row.approved().current(), row.approved().previous(), pValue,
            posterior);
    }

    /**
     * The reference of one level: its rate, the Pearson dispersion of its units, floored at 1, and the gamma prior
     * of their rates.
     *
     * @param rate       counted awards per member of the level
     * @param dispersion the variance-to-mean ratio of the unit counts
     * @param prior      the prior of the unit rates
     */
    private record Level(double rate, double dispersion, RatePrior prior) {

        static Level of(List<UnitComparisonRow> units, UnitTotals totals) {
            double rate = totals.members() == 0 ? 0 : (double) totals.approved().current() / totals.members();
            double pearson = 0;
            if (rate > 0) {
                for (UnitComparisonRow unit : units) {
                    double expected = unit.members() * rate;
                    double deviation = unit.approved().current() - expected;
                    pearson += deviation * deviation / expected;
                }
            }
            double dispersion = units.size() > 1 ? Math.max(1, pearson / (units.size() - 1)) : 1;
            return new Level(rate, dispersion, RatePrior.of(units));
        }
    }
}
