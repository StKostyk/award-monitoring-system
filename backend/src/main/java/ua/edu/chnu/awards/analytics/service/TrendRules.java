package ua.edu.chnu.awards.analytics.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.springframework.stereotype.Component;

import ua.edu.chnu.awards.analytics.dto.AnalyticsTrends;
import ua.edu.chnu.awards.analytics.dto.CategoryTrend;
import ua.edu.chnu.awards.analytics.dto.SourceTrend;
import ua.edu.chnu.awards.analytics.dto.UnitFigures;
import ua.edu.chnu.awards.award.dto.SourceSpelling;
import ua.edu.chnu.awards.award.dto.YearRange;

/**
 * The categories and awarding organisations that rose or fell between the previous period and the period: the exact
 * conditional test of the two periods, with the Benjamini-Hochberg procedure at q = 0.10 across the categories, and
 * separately across the awarding organisations, the largest changes first.
 */
@Component
public class TrendRules {

    /** The most entries per direction. */
    static final int LIMIT = 5;
    /** The fewest counted awards over both periods before an entry is listed. */
    static final long MINIMUM = 3;

    /**
     * The trends of a unit.
     *
     * @param figures  the aggregates
     * @param period   the calendar years
     * @param previous the previous period
     * @param share    the period's share of the time of both periods (see {@link PeriodHelper#share})
     * @return up to 5 rising and 5 falling categories and awarding organisations
     */
    public AnalyticsTrends of(UnitFigures figures, YearRange period, YearRange previous, double share) {
        List<CategoryTrend> categories = UnitFiguresHelper.byCategory(figures, period, previous).stream()
            .map(comparison -> CategoryTrend.of(comparison.category(),
                UnitFiguresHelper.compared(comparison.count(), comparison.previous(), period, previous)))
            .toList();
        return new AnalyticsTrends(
            directions(categories, new Counts<>(CategoryTrend::current, CategoryTrend::previous,
                CategoryTrend::delta, trend -> trend.category().name()), share),
            directions(sources(figures, period, previous), new Counts<>(SourceTrend::current, SourceTrend::previous,
                SourceTrend::delta, SourceTrend::name), share));
    }

    private static List<SourceTrend> sources(UnitFigures figures, YearRange period, YearRange previous) {
        Map<String, long[]> counts = new HashMap<>();
        Map<String, Map<String, Long>> spellings = new HashMap<>();
        add(figures.sources(), 0, counts, spellings);
        add(figures.previousSources(), 1, counts, spellings);
        return counts.entrySet().stream()
            .map(entry -> SourceTrend.of(spelling(spellings.get(entry.getKey())),
                UnitFiguresHelper.compared(entry.getValue()[0], entry.getValue()[1], period, previous)))
            .toList();
    }

    private static void add(List<SourceSpelling> sources, int slot, Map<String, long[]> counts,
                            Map<String, Map<String, Long>> spellings) {
        for (SourceSpelling source : sources) {
            counts.computeIfAbsent(source.key(), key -> new long[2])[slot] += source.count();
            spellings.computeIfAbsent(source.key(), key -> new HashMap<>())
                .merge(source.spelling(), source.count(), Long::sum);
        }
    }

    private static String spelling(Map<String, Long> spellings) {
        return spellings.entrySet().stream()
            .min(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
            .orElseThrow().getKey();
    }

    private static <T> AnalyticsTrends.Directions<T> directions(List<T> entries, Counts<T> counts, double share) {
        List<T> listed = entries.stream()
            .filter(entry -> counts.current().apply(entry) + counts.previous().apply(entry) >= MINIMUM)
            .toList();
        double[] pValues = listed.stream().mapToDouble(entry -> CountStatisticsUtils.periodsPValue(
            counts.current().apply(entry), counts.previous().apply(entry), share)).toArray();
        boolean[] changed = CountStatisticsUtils.benjaminiHochberg(pValues, HighlightRules.FALSE_DISCOVERY_RATE);
        List<T> rising = new ArrayList<>();
        List<T> falling = new ArrayList<>();
        for (int i = 0; i < listed.size(); i++) {
            T entry = listed.get(i);
            int direction = CountStatisticsUtils.direction(counts.current().apply(entry),
                counts.previous().apply(entry), share);
            if (changed[i] && direction != 0) {
                (direction > 0 ? rising : falling).add(entry);
            }
        }
        rising.sort(Comparator.comparing(counts.delta()).reversed().thenComparing(counts.name()));
        falling.sort(Comparator.comparing(counts.delta()).thenComparing(counts.name()));
        return new AnalyticsTrends.Directions<>(rising.stream().limit(LIMIT).toList(),
            falling.stream().limit(LIMIT).toList());
    }

    /**
     * How to read the counts of a trend entry.
     *
     * @param current  the count of the period
     * @param previous the count of the previous period
     * @param delta    the change
     * @param name     the name ties are ordered by
     * @param <T>      the entry type
     */
    private record Counts<T>(Function<T, Long> current, Function<T, Long> previous, Function<T, Long> delta,
                             Function<T, String> name) {
    }
}
