package ua.edu.chnu.awards.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.analytics.dto.TrendProjection;
import ua.edu.chnu.awards.analytics.dto.UnitYearCount;
import ua.edu.chnu.awards.award.dto.YearRange;

class ProjectionHelperTest {

    private static final int CURRENT_YEAR = 2026;

    @Test
    void ac4_theCompleteYearsAreTheBasisAndTheSimplestExactModelWins() {
        TrendProjection projection = ProjectionHelper.of(years(2022, 10, 12, 14, 16, 1), CURRENT_YEAR);

        assertThat(projection.status()).isEqualTo(TrendProjection.Status.PROJECTED);
        assertThat(projection.basis()).isEqualTo(new YearRange(2022, 2025));
        assertThat(projection.model()).isEqualTo(TrendProjection.Model.DRIFT);
        assertThat(projection.slope()).isEqualByComparingTo(new BigDecimal("2.0"));
        assertThat(projection.year()).isEqualTo(CURRENT_YEAR);
        assertThat(projection.estimate()).isEqualTo(18L);
        assertThat(projection.lower()).isEqualTo(11L);
        assertThat(projection.upper()).isEqualTo(25L);
    }

    @Test
    void ac4_aFlatSeriesTakesTheMeanWithTheRootMeanSquareErrorAsSpread() {
        TrendProjection projection = ProjectionHelper.of(years(2021, 30, 28, 31, 29, 30), CURRENT_YEAR);

        assertThat(projection.model()).isEqualTo(TrendProjection.Model.MEAN);
        assertThat(projection.slope()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(projection.estimate()).isEqualTo(30L);
        assertThat(projection.lower()).isEqualTo(21L);
        assertThat(projection.upper()).isEqualTo(39L);
    }

    @Test
    void ac4_aNoisySeriesTakesTheMeanWithinTheWiderLeastSquaresInterval() {
        TrendProjection projection = ProjectionHelper.of(years(2022, 20, 30, 10, 25), CURRENT_YEAR);

        assertThat(projection.model()).isEqualTo(TrendProjection.Model.MEAN);
        assertThat(projection.estimate()).isEqualTo(21L);
        assertThat(projection.lower()).isZero();
        assertThat(projection.upper()).isEqualTo(68L);
    }

    @Test
    void ac4_theLeastSquaresHalfWidthFollowsTheStudentInterval() {
        assertThat(ProjectionHelper.leastSquaresHalfWidth(new double[] {30, 28, 31, 29, 30}))
            .isCloseTo(4.447, within(0.002));
        assertThat(ProjectionHelper.leastSquaresHalfWidth(new double[] {10, 12, 14, 16})).isCloseTo(0, within(1e-9));
    }

    @Test
    void ac4_theStudentQuantileIsTabulatedThenApproximated() {
        assertThat(ProjectionHelper.studentQuantile(2)).isEqualTo(2.920);
        assertThat(ProjectionHelper.studentQuantile(30)).isEqualTo(1.697);
        assertThat(ProjectionHelper.studentQuantile(60)).isCloseTo(1.671, within(0.001));
    }

    @Test
    void ac4_aFallingSeriesIsClampedAtZero() {
        TrendProjection projection = ProjectionHelper.of(years(2022, 40, 30, 20, 10), CURRENT_YEAR);

        assertThat(projection.slope()).isEqualByComparingTo(new BigDecimal("-10.0"));
        assertThat(projection.estimate()).isZero();
        assertThat(projection.lower()).isZero();
        assertThat(projection.upper()).isZero();
    }

    @Test
    void ac9_2_15_1_theEstimateIsNeverBelowTheCountSoFar() {
        TrendProjection projection = ProjectionHelper.of(years(2022, 40, 30, 20, 10, 3), CURRENT_YEAR);

        assertThat(projection.estimate()).isEqualTo(3L);
        assertThat(projection.lower()).isEqualTo(3L);
        assertThat(projection.upper()).isEqualTo(6L);
    }

    @Test
    void ac9_2_15_2_theIntervalIsNeverBelowTheCountSoFar() {
        TrendProjection projection = ProjectionHelper.of(years(2022, 20, 30, 10, 25, 5), CURRENT_YEAR);

        assertThat(projection.estimate()).isEqualTo(21L);
        assertThat(projection.lower()).isEqualTo(5L);
        assertThat(projection.upper()).isEqualTo(68L);
    }

    @Test
    void ac9_2_15_3_aForecastAboveTheCountSoFarIsUnchanged() {
        TrendProjection projection = ProjectionHelper.of(years(2022, 10, 12, 14, 16, 4), CURRENT_YEAR);

        assertThat(projection.estimate()).isEqualTo(18L);
        assertThat(projection.lower()).isEqualTo(11L);
        assertThat(projection.upper()).isEqualTo(25L);
    }

    @Test
    void ac9_2_15_3_aPeriodEndingBeforeTheForecastYearHasNoFloor() {
        TrendProjection projection = ProjectionHelper.of(years(2020, 40, 30, 20, 10), CURRENT_YEAR);

        assertThat(projection.year()).isEqualTo(2024);
        assertThat(projection.estimate()).isZero();
    }

    @Test
    void ac4_aLineWinsWhenItForecastsBetterThanTheDrift() {
        TrendProjection projection = ProjectionHelper.of(years(2020, 10, 20, 18, 30, 34, 40), CURRENT_YEAR);

        assertThat(projection.model()).isEqualTo(TrendProjection.Model.LINEAR);
    }

    @Test
    void ac4_fewerThanFourCompleteYearsGiveNoForecast() {
        assertThat(ProjectionHelper.of(years(2023, 3, 4, 5, 6), CURRENT_YEAR)).isEqualTo(TrendProjection.TOO_FEW_YEARS);
        assertThat(ProjectionHelper.of(years(2026, 5), CURRENT_YEAR).model()).isNull();
    }

    private static List<UnitYearCount> years(int from, long... totals) {
        return IntStream.range(0, totals.length)
            .mapToObj(index -> new UnitYearCount(from + index, totals[index], totals[index], 0)).toList();
    }
}
