package ua.edu.chnu.awards.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.analytics.config.AnalyticsProperties;
import ua.edu.chnu.awards.analytics.dto.Figure;
import ua.edu.chnu.awards.analytics.dto.UnitComparisonRow;
import ua.edu.chnu.awards.analytics.dto.UnitHighlight;
import ua.edu.chnu.awards.analytics.dto.UnitTotals;
import ua.edu.chnu.awards.organization.dto.OrganizationRef;
import ua.edu.chnu.awards.organization.entity.OrganizationType;

class HighlightRulesTest {

    private static final int MIN_GROUP_SIZE = 5;
    private static final long SMALL_GROUP = 3;
    private static final double EQUAL = 0.5;
    private static final int STEADY_UNITS = 4;

    private final HighlightRules rules = new HighlightRules(new AnalyticsProperties(MIN_GROUP_SIZE, 500, 10,
        Duration.ofMinutes(5), Duration.ofDays(2)));

    @Test
    void aDepartmentWithoutAwardsIsNamedForThatAlone() {
        assertThat(types(row(1, SMALL_GROUP, 0, 8), totals(40, 10))).containsExactly(UnitHighlight.Type.NO_AWARDS);
    }

    @Test
    void ac1_aGrowthNeedsTheExactTestToReject() {
        List<UnitHighlight> growth = rules.of(steady(row(1, SMALL_GROUP, 20, 5)), totals(20, 3), EQUAL);

        assertThat(growth).extracting(UnitHighlight::type).containsExactly(UnitHighlight.Type.GROWTH);
        assertThat(growth.getFirst().pValue()).isCloseTo(0.004077315330505371, within(1e-12));
        assertThat(growth.getFirst().posterior()).isNull();
        assertThat(types(row(1, SMALL_GROUP, 6, 4), totals(6, 3))).isEmpty();
    }

    @Test
    void ac1_aDeclineNeedsTheExactTestToReject() {
        List<UnitHighlight> decline = rules.of(steady(row(1, SMALL_GROUP, 2, 12)), totals(2, 3), EQUAL);

        assertThat(decline).extracting(UnitHighlight::type).containsExactly(UnitHighlight.Type.DECLINE);
        assertThat(decline.getFirst().pValue()).isCloseTo(0.012939453125, within(1e-12));
        assertThat(types(row(1, SMALL_GROUP, 2, 4), totals(2, 3))).isEmpty();
    }

    @Test
    void ac1_aPartialCurrentYearIsNoDecline() {
        UnitComparisonRow row = row(1, SMALL_GROUP, 150, 210);

        assertThat(rules.of(steady(row), totals(150, 3), EQUAL)).extracting(UnitHighlight::type)
            .containsExactly(UnitHighlight.Type.DECLINE);
        assertThat(rules.of(steady(row), totals(150, 3), 4.08 / 9.08)).isEmpty();
    }

    @Test
    void ac1_aHigherRateEarlyInTheRunningYearWithFewerAwardsIsNoGrowth() {
        UnitComparisonRow row = row(1, SMALL_GROUP, 10, 100);

        assertThat(rules.of(List.of(row), totals(10, 3), 0.04)).isEmpty();
    }

    @Test
    void ac3_aPriorWithoutMeaningfulSpreadPoolsEveryDepartment() {
        List<UnitComparisonRow> rows = List.of(row(1, 1_000_000, 100_000, 100_000),
            row(2, 1_000_000, 100_001, 100_001), row(3, 1_000_000, 99_999, 99_999));

        assertThat(RatePrior.of(rows).variance()).isZero();
        assertThat(rules.of(rows, totals(300_000, 3_000_000), EQUAL)).isEmpty();
    }

    @Test
    void ac1_benjaminiHochbergAcrossTheLevelDropsAFlagThatPassesAlone() {
        UnitComparisonRow rising = row(1, SMALL_GROUP, 10, 3);

        assertThat(types(rising, totals(10, 3))).containsExactly(UnitHighlight.Type.GROWTH);
        assertThat(rules.of(List.of(rising, row(2, SMALL_GROUP, 5, 5), row(3, SMALL_GROUP, 5, 5),
            row(4, SMALL_GROUP, 5, 5)), totals(25, 12), EQUAL)).isEmpty();
    }

    @Test
    void ac3_aLaggingDepartmentHasAPosteriorOfAtLeastNinetyPercentBelowThreeQuartersOfTheLevel() {
        List<UnitComparisonRow> rows = List.of(row(1, 40, 3, 3), row(2, 20, 10, 10), row(3, 20, 12, 12),
            row(4, 20, 14, 14), row(5, 20, 12, 12));

        List<UnitHighlight> highlights = rules.of(rows, totals(51, 120), EQUAL);

        assertThat(highlights).extracting(UnitHighlight::type, highlight -> highlight.unit().id())
            .containsExactly(tuple(UnitHighlight.Type.BELOW_AVERAGE, 1L));
        assertThat(highlights.getFirst().posterior()).isCloseTo(0.997532, within(1e-6));
        assertThat(highlights.getFirst().pValue()).isNull();
    }

    @Test
    void ac3_aLowRateWithAPosteriorUnderNinetyPercentIsNotLagging() {
        List<UnitComparisonRow> rows = List.of(row(1, 20, 2, 2), row(2, 20, 10, 10), row(3, 20, 12, 12),
            row(4, 20, 14, 14), row(5, 20, 12, 12));

        assertThat(rules.of(rows, totals(50, 100), EQUAL)).isEmpty();
    }

    @Test
    void ac3_aSmallDepartmentWithALowRawRateIsNotLaggingWithoutSpreadBetweenDepartments() {
        List<UnitComparisonRow> rows = List.of(row(1, MIN_GROUP_SIZE, 1, 1), row(2, 20, 10, 10),
            row(3, 20, 12, 12), row(4, 20, 8, 8), row(5, 20, 10, 10));

        assertThat(rules.of(rows, totals(41, 85), EQUAL)).isEmpty();
    }

    @Test
    void ac3_belowAverageNeedsTheMinimumGroup() {
        HighlightRules largeGroups = new HighlightRules(new AnalyticsProperties(21, 500, 10, Duration.ofMinutes(5),
            Duration.ofDays(2)));
        List<UnitComparisonRow> rows = List.of(row(1, 20, 1, 1), row(2, 20, 10, 10), row(3, 20, 12, 12),
            row(4, 20, 14, 14), row(5, 20, 12, 12));

        assertThat(rules.of(rows, totals(49, 100), EQUAL)).extracting(UnitHighlight::type)
            .containsExactly(UnitHighlight.Type.BELOW_AVERAGE);
        assertThat(largeGroups.of(rows, totals(49, 100), EQUAL)).isEmpty();
    }

    @Test
    void ac2_aboveAverageNeedsACountBeyondTheNegativeBinomialFunnel() {
        List<UnitComparisonRow> rows = new ArrayList<>(List.of(row(1, 100, 200, 200)));
        LongStream.rangeClosed(2, 21).forEach(id -> rows.add(row(id, 100, 100, 100)));

        List<UnitHighlight> highlights = rules.of(rows, totals(2200, 2100), EQUAL);

        assertThat(highlights).extracting(UnitHighlight::type, highlight -> highlight.unit().id())
            .containsExactly(tuple(UnitHighlight.Type.ABOVE_AVERAGE, 1L));
        assertThat(highlights.getFirst().pValue()).isCloseTo(0.000164444, within(1e-8));
    }

    @Test
    void ac2_aHighRateInsideTheOverdispersedFunnelIsNotAboveAverage() {
        List<UnitComparisonRow> rows = List.of(row(1, 20, 30, 30), row(2, 20, 10, 10), row(3, 20, 10, 10),
            row(4, 20, 10, 10), row(5, 20, 10, 10));

        assertThat(rules.of(rows, totals(70, 100), EQUAL)).isEmpty();
    }

    @Test
    void ac2_aDepartmentBeyondTheFacultyFunnelIsAboveAverage() {
        List<UnitComparisonRow> rows = new ArrayList<>(List.of(row(1, 100, 200, 200)));
        LongStream.rangeClosed(2, 21).forEach(id -> rows.add(row(id, 100, 100, 100)));

        assertThat(rules.of(rows, totals(2200, 2100), EQUAL)).extracting(UnitHighlight::type)
            .containsExactly(UnitHighlight.Type.ABOVE_AVERAGE);
    }

    @Test
    void rowsWithoutMembersAndTheLevelRowAreLeftOutAndGapsComeFirst() {
        UnitComparisonRow growing = row(1, SMALL_GROUP, 20, 5);
        UnitComparisonRow empty = row(2, SMALL_GROUP, 0, 0);
        UnitComparisonRow withoutMembers = row(3, 0, 0, 9);
        UnitComparisonRow facultyLevel = new UnitComparisonRow(unit(4), true, true, 3, Figure.of(0, 0), 0, null,
            null, 0, List.of(), null);

        List<UnitComparisonRow> rows = new ArrayList<>(List.of(growing, empty, withoutMembers, facultyLevel));
        rows.addAll(steady(row(5, 0, 0, 0)).subList(1, STEADY_UNITS + 1));

        List<UnitHighlight> highlights = rules.of(rows, totals(20, 9), EQUAL);

        assertThat(highlights).extracting(UnitHighlight::type, highlight -> highlight.unit().id(),
                UnitHighlight::current, UnitHighlight::previous)
            .containsExactly(tuple(UnitHighlight.Type.NO_AWARDS, 2L, 0L, 0L),
                tuple(UnitHighlight.Type.GROWTH, 1L, 20L, 5L));
    }

    @Test
    void ac1_anOverdispersedLevelTestsItsUnitsBetaBinomially() {
        List<UnitComparisonRow> rows = List.of(row(1, SMALL_GROUP, 20, 2), row(2, SMALL_GROUP, 2, 20),
            row(3, SMALL_GROUP, 18, 3), row(4, SMALL_GROUP, 3, 18));

        assertThat(rules.of(rows, totals(43, 12), EQUAL)).isEmpty();
        assertThat(CountStatisticsUtils.periodsPValue(20, 2, EQUAL)).isLessThan(0.001);
    }

    @Test
    void ac1_aLevelWithOneCountedUnitTestsItAgainstItsOwnDispersion() {
        assertThat(types(row(1, SMALL_GROUP, 20, 5), totals(20, 3))).isEmpty();
    }

    private static List<UnitComparisonRow> steady(UnitComparisonRow row) {
        List<UnitComparisonRow> rows = new ArrayList<>(List.of(row));
        LongStream.rangeClosed(11, 10 + STEADY_UNITS).forEach(id -> rows.add(row(id, SMALL_GROUP, 10, 10)));
        return rows;
    }

    private List<UnitHighlight.Type> types(UnitComparisonRow row, UnitTotals totals) {
        return rules.of(List.of(row), totals, EQUAL).stream().map(UnitHighlight::type).toList();
    }

    private static UnitComparisonRow row(long id, long members, long current, long previous) {
        return new UnitComparisonRow(unit(id), false, true, members, Figure.of(current, previous), 0, null, null, 0,
            List.of(), null);
    }

    private static OrganizationRef unit(long id) {
        return new OrganizationRef(id, "Department " + id, "Кафедра " + id, "D" + id, OrganizationType.DEPARTMENT);
    }

    private static UnitTotals totals(long approved, long members) {
        return new UnitTotals(Figure.of(approved, 0), Figure.of(0, 0), approved, 0, 0, members, null);
    }
}
