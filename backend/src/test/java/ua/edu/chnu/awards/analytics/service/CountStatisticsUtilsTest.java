package ua.edu.chnu.awards.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class CountStatisticsUtilsTest {

    private static final double TOLERANCE = 1e-9;

    @Test
    void logGammaMatchesKnownValues() {
        assertThat(CountStatisticsUtils.logGamma(0.5)).isCloseTo(0.5723649429247004, within(TOLERANCE));
        assertThat(CountStatisticsUtils.logGamma(10)).isCloseTo(12.801827480081467, within(TOLERANCE));
        assertThat(CountStatisticsUtils.logGamma(1000.5)).isCloseTo(5908.674175848678, within(1e-7));
    }

    @Test
    void binomialCdfAtHalf() {
        assertThat(CountStatisticsUtils.binomialCdf(3, 10, 0.5)).isCloseTo(0.171875, within(TOLERANCE));
        assertThat(CountStatisticsUtils.binomialCdf(-1, 10, 0.5)).isZero();
        assertThat(CountStatisticsUtils.binomialCdf(10, 10, 0.5)).isEqualTo(1.0);
    }

    @Test
    void ac1_theTwoSidedExactTestDoublesTheSmallerTail() {
        assertThat(CountStatisticsUtils.periodsPValue(8, 2, 0.5)).isCloseTo(0.109375, within(TOLERANCE));
        assertThat(CountStatisticsUtils.periodsPValue(2, 12, 0.5)).isCloseTo(0.012939453125, within(TOLERANCE));
        assertThat(CountStatisticsUtils.periodsPValue(0, 0, 0.5)).isEqualTo(1.0);
        assertThat(CountStatisticsUtils.periodsPValue(3, 5, 0)).isEqualTo(1.0);
    }

    @Test
    void ac1_aShorterCurrentPeriodLowersTheExpectedShare() {
        assertThat(CountStatisticsUtils.periodsPValue(40, 60, 0.5)).isCloseTo(0.056887933640980784,
            within(TOLERANCE));
        assertThat(CountStatisticsUtils.periodsPValue(40, 60, 0.4)).isEqualTo(1.0);
    }

    @Test
    void ac1_theExactTestStaysFiniteForLargeCounts() {
        assertThat(CountStatisticsUtils.periodsPValue(2000, 2000, 0.5)).isEqualTo(1.0);
        assertThat(CountStatisticsUtils.periodsPValue(1800, 2200, 0.5)).isCloseTo(2.721567768244926e-10,
            within(1e-12));
    }

    @Test
    void ac1_aDirectionNeedsTheRateAndTheCountToAgree() {
        assertThat(CountStatisticsUtils.direction(20, 5, 0.5)).isEqualTo(1);
        assertThat(CountStatisticsUtils.direction(2, 12, 0.5)).isEqualTo(-1);
        assertThat(CountStatisticsUtils.direction(10, 100, 0.04)).isZero();
        assertThat(CountStatisticsUtils.direction(110, 100, 0.6)).isZero();
    }

    @Test
    void ac1_benjaminiHochbergRejectsUpToTheLargestRankUnderItsLine() {
        assertThat(CountStatisticsUtils.benjaminiHochberg(new double[] {0.01, 0.04, 0.03, 0.2}, 0.1))
            .containsExactly(true, true, true, false);
        assertThat(CountStatisticsUtils.benjaminiHochberg(new double[] {0.03, 0.04}, 0.05))
            .containsExactly(true, true);
        assertThat(CountStatisticsUtils.benjaminiHochberg(new double[] {0.0923, 1, 1, 1}, 0.1))
            .containsExactly(false, false, false, false);
        assertThat(CountStatisticsUtils.benjaminiHochberg(new double[0], 0.1)).isEmpty();
    }

    @Test
    void ac2_upperTailIsPoissonWithoutOverdispersion() {
        assertThat(CountStatisticsUtils.upperTail(3, 1, 1)).isCloseTo(0.08030139707139418, within(TOLERANCE));
        assertThat(CountStatisticsUtils.upperTail(3, 1, 0.5)).isCloseTo(0.08030139707139418, within(TOLERANCE));
        assertThat(CountStatisticsUtils.upperTail(2000, 2000, 1)).isCloseTo(0.5029735484442025, within(1e-7));
        assertThat(CountStatisticsUtils.upperTail(0, 4, 1)).isEqualTo(1.0);
    }

    @Test
    void ac2_upperTailIsNegativeBinomialWithOverdispersion() {
        assertThat(CountStatisticsUtils.upperTail(2, 2, 2)).isCloseTo(0.5, within(TOLERANCE));
        assertThat(CountStatisticsUtils.upperTail(200, 104.76190476190476, 4.545454545454546))
            .isCloseTo(0.000164444, within(1e-8));
    }

    @Test
    void ac3_regularizedLowerGammaBySeriesAndContinuedFraction() {
        assertThat(CountStatisticsUtils.regularizedGammaP(3, 2)).isCloseTo(0.32332358381693654, within(TOLERANCE));
        assertThat(CountStatisticsUtils.regularizedGammaP(0.5, 0.1)).isCloseTo(0.34527915398142317,
            within(TOLERANCE));
        assertThat(CountStatisticsUtils.regularizedGammaP(100, 100)).isCloseTo(0.5132987982791487,
            within(TOLERANCE));
        assertThat(CountStatisticsUtils.regularizedGammaP(1, 40)).isCloseTo(1.0, within(TOLERANCE));
        assertThat(CountStatisticsUtils.regularizedGammaP(2, 0)).isZero();
    }
}
