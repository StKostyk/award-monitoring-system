package ua.edu.chnu.awards.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.SplittableRandom;

import org.junit.jupiter.api.Test;

class OverdispersedTrendTest {

    private static final double TOLERANCE = 1e-9;
    private static final int UNITS = 90;
    private static final int REPLICATIONS = 300;
    private static final int MIN_MEMBERS = 8;
    private static final int MAX_MEMBERS = 25;
    private static final double RATE = 1.0;
    private static final double NEGATIVE_BINOMIAL_SHAPE = 5;
    private static final long[] CURRENT = {20, 2, 18, 3};
    private static final long[] PREVIOUS = {2, 20, 3, 18};

    @Test
    void logGammaHoldsBelowOneHalf() {
        assertThat(CountStatisticsUtils.logGamma(0.1)).isCloseTo(2.252712651734206, within(TOLERANCE));
        assertThat(CountStatisticsUtils.logGamma(0.3)).isCloseTo(1.0957979948180756, within(TOLERANCE));
        assertThatThrownBy(() -> CountStatisticsUtils.logGamma(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void ac1_theChiSquareUpperTailMatchesItsTable() {
        assertThat(CountStatisticsUtils.chiSquareUpperTail(30, 10)).isCloseTo(0.000856641210775301,
            within(TOLERANCE));
        assertThat(CountStatisticsUtils.chiSquareUpperTail(5, 10)).isCloseTo(0.8911780189141513, within(TOLERANCE));
        assertThat(CountStatisticsUtils.chiSquareUpperTail(0, 4)).isEqualTo(1.0);
    }

    @Test
    void ac1_theBetaBinomialTestDoublesTheSmallerTail() {
        assertThat(CountStatisticsUtils.betaBinomialPValue(8, 10, 2, 2)).isCloseTo(0.40559440559440585,
            within(TOLERANCE));
        assertThat(CountStatisticsUtils.betaBinomialPValue(2, 14, 1.6, 2.4)).isCloseTo(0.44471120063102987,
            within(TOLERANCE));
        assertThat(CountStatisticsUtils.betaBinomialPValue(40, 100, 5, 5)).isCloseTo(0.5731542164099681,
            within(TOLERANCE));
        assertThat(CountStatisticsUtils.betaBinomialPValue(0, 0, 1, 1)).isEqualTo(1.0);
    }

    @Test
    void ac1_theIntraclassCorrelationIsEstimatedByMoments() {
        assertThat(CountStatisticsUtils.intraclassCorrelation(CURRENT, PREVIOUS, 0.5)).isCloseTo(253.0 / 441,
            within(TOLERANCE));
        assertThat(CountStatisticsUtils.intraclassCorrelation(new long[] {5, 5}, new long[] {5, 5}, 0.5))
            .isZero();
    }

    @Test
    void ac1_anOverdispersedPanelSwitchesToTheBetaBinomialTest() {
        double[] pValues = CountStatisticsUtils.periodsPValues(CURRENT, PREVIOUS, 0.5);

        assertThat(pValues[0]).isCloseTo(0.5403192182354373, within(TOLERANCE));
        assertThat(pValues[2]).isCloseTo(0.6238903807643914, within(TOLERANCE));
        assertThat(CountStatisticsUtils.periodsPValue(CURRENT[0], PREVIOUS[0], 0.5)).isLessThan(0.001);
    }

    @Test
    void ac1_aPanelWithoutOverdispersionKeepsTheExactBinomialTest() {
        long[] current = {12, 9, 30, 0, 7};
        long[] previous = {10, 11, 26, 0, 9};

        double[] pValues = CountStatisticsUtils.periodsPValues(current, previous, 0.5);

        for (int i = 0; i < current.length; i++) {
            assertThat(pValues[i]).isEqualTo(CountStatisticsUtils.periodsPValue(current[i], previous[i], 0.5));
        }
    }

    @Test
    void ac1_withoutTimeEveryUnitKeepsAPValueOfOne() {
        assertThat(CountStatisticsUtils.periodsPValues(CURRENT, PREVIOUS, 0)).containsOnly(1.0);
        assertThat(CountStatisticsUtils.periodsPValues(new long[0], new long[0], 0.5)).isEmpty();
    }

    @Test
    void ac3_overdispersedCountsLoseTheirFalseFlags() {
        Flags flags = simulate(NEGATIVE_BINOMIAL_SHAPE);

        assertThat(flags.binomial()).isGreaterThan(5);
        assertThat(flags.switched()).isLessThan(0.2);
    }

    @Test
    void ac3_poissonCountsKeepTheirFlagsInExpectation() {
        Flags flags = simulate(0);

        assertThat(flags.binomial()).isLessThan(0.1);
        assertThat(flags.switched()).isCloseTo(flags.binomial(), within(0.03));
    }

    private static Flags simulate(double shape) {
        SplittableRandom random = new SplittableRandom(20_261_207L);
        int[] members = new int[UNITS];
        for (int i = 0; i < UNITS; i++) {
            members[i] = random.nextInt(MIN_MEMBERS, MAX_MEMBERS + 1);
        }
        long binomial = 0;
        long switched = 0;
        for (int rep = 0; rep < REPLICATIONS; rep++) {
            long[] current = new long[UNITS];
            long[] previous = new long[UNITS];
            double[] exact = new double[UNITS];
            for (int i = 0; i < UNITS; i++) {
                current[i] = draw(random, members[i] * RATE, shape);
                previous[i] = draw(random, members[i] * RATE, shape);
                exact[i] = CountStatisticsUtils.periodsPValue(current[i], previous[i], 0.5);
            }
            binomial += count(CountStatisticsUtils.benjaminiHochberg(exact, HighlightRules.FALSE_DISCOVERY_RATE));
            switched += count(CountStatisticsUtils.benjaminiHochberg(
                CountStatisticsUtils.periodsPValues(current, previous, 0.5), HighlightRules.FALSE_DISCOVERY_RATE));
        }
        return new Flags((double) binomial / REPLICATIONS, (double) switched / REPLICATIONS);
    }

    private static long draw(SplittableRandom random, double mean, double shape) {
        return poisson(random, shape > 0 ? gamma(random, shape) * mean / shape : mean);
    }

    private static long poisson(SplittableRandom random, double mean) {
        double limit = Math.exp(-mean);
        double product = random.nextDouble();
        long count = 0;
        while (product > limit) {
            product *= random.nextDouble();
            count++;
        }
        return count;
    }

    private static double gamma(SplittableRandom random, double shape) {
        double d = shape - 1.0 / 3;
        double c = 1 / Math.sqrt(9 * d);
        while (true) {
            double z = random.nextGaussian();
            double v = Math.pow(1 + c * z, 3);
            if (v > 0 && Math.log(random.nextDouble()) < z * z / 2 + d - d * v + d * Math.log(v)) {
                return d * v;
            }
        }
    }

    private static long count(boolean[] flags) {
        long count = 0;
        for (boolean flag : flags) {
            count += flag ? 1 : 0;
        }
        return count;
    }

    private record Flags(double binomial, double switched) {
    }
}
