package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.document.dto.RiskCurvePoint;
import ua.edu.chnu.awards.document.service.LearnThenTestUtils.Computation;
import ua.edu.chnu.awards.document.service.LearnThenTestUtils.UnitBin;

class LearnThenTestUtilsTest {

    private static final double EPSILON = 0.02;
    private static final double DELTA = 0.10;
    private static final int RUNS = 10_000;
    private static final int CALIBRATION_UNITS = 500;
    private static final int LEVELS = 101;
    private static final double WRONG_SLOPE = 0.3;

    @Test
    void ac5_1_binomial_cdf_matches_the_exact_sum() {
        assertThat(LearnThenTestUtils.binomialCdf(186, EPSILON, 0)).isCloseTo(Math.pow(0.98, 186), within(1e-12));
        double exact = 0;
        for (int i = 0; i <= 2; i++) {
            exact += choose(10, i) * Math.pow(0.3, i) * Math.pow(0.7, 10 - i);
        }
        assertThat(LearnThenTestUtils.binomialCdf(10, 0.3, 2)).isCloseTo(exact, within(1e-12));
        assertThat(LearnThenTestUtils.binomialCdf(5, 0.3, 5)).isEqualTo(1);
    }

    @Test
    void ac5_1_the_walk_stops_at_the_first_failing_threshold_and_keeps_the_one_before() {
        List<UnitBin> bins = List.of(bin("1.00", 1, 0), bin("0.98", 13, 2), bin("0.95", 7, 0),
            bin("0.06", 165, 145));

        Computation result = LearnThenTestUtils.compute(bins, EPSILON, DELTA);

        assertThat(result.threshold()).isEqualByComparingTo("0.99");
        assertThat(result.units()).isEqualTo(186);
        assertThat(result.errors()).isZero();
        assertThat(result.curve()).extracting(RiskCurvePoint::threshold)
            .containsExactly(new BigDecimal("0.99"), new BigDecimal("0.98"));
        RiskCurvePoint failing = result.curve().get(1);
        assertThat(failing.units()).isEqualTo(14);
        assertThat(failing.errors()).isEqualTo(2);
        assertThat(failing.pValue()).isGreaterThan(DELTA);
    }

    @Test
    void ac5_1_threshold_is_one_when_the_first_test_fails() {
        Computation result = LearnThenTestUtils.compute(List.of(bin("0.99", 10, 3), bin("0.40", 10, 5)), EPSILON,
            DELTA);

        assertThat(result.threshold()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(result.errors()).isZero();
        assertThat(result.curve()).hasSize(1);
    }

    @Test
    void ac5_1_without_units_nothing_passes() {
        Computation result = LearnThenTestUtils.compute(List.of(), EPSILON, DELTA);

        assertThat(result.threshold()).isEqualByComparingTo(BigDecimal.ONE);
        assertThat(result.units()).isZero();
    }

    @Test
    void ac5_1_clean_units_walk_down_to_the_last_tested_threshold() {
        Computation result = LearnThenTestUtils.compute(List.of(bin("0.99", 400, 0)), EPSILON, DELTA);

        assertThat(result.threshold()).isEqualByComparingTo("0.50");
        assertThat(result.curve()).hasSize(LearnThenTestUtils.HIGHEST - LearnThenTestUtils.LOWEST + 1);
    }

    @Test
    void ac5_2_the_joint_risk_stays_within_epsilon_with_probability_one_minus_delta() {
        Random random = new Random(20_261_204L);
        int violations = 0;
        int passing = 0;
        for (int run = 0; run < RUNS; run++) {
            Computation result = LearnThenTestUtils.compute(sample(random), EPSILON, DELTA);
            if (result.threshold().compareTo(BigDecimal.ONE) < 0) {
                passing++;
            }
            if (trueRisk(result.threshold()) > EPSILON) {
                violations++;
            }
        }
        double interval = 3 * Math.sqrt(DELTA * (1 - DELTA) / RUNS);

        assertThat((double) violations / RUNS).isLessThanOrEqualTo(DELTA + interval);
        assertThat(passing).as("the walk passes thresholds below 1").isGreaterThan(RUNS / 2);
    }

    private static List<UnitBin> sample(Random random) {
        int[] units = new int[LEVELS];
        int[] wrong = new int[LEVELS];
        for (int i = 0; i < CALIBRATION_UNITS; i++) {
            int level = random.nextInt(LEVELS);
            units[level]++;
            if (random.nextDouble() < wrongShare(level)) {
                wrong[level]++;
            }
        }
        List<UnitBin> bins = new ArrayList<>();
        for (int level = 0; level < LEVELS; level++) {
            if (units[level] > 0) {
                bins.add(new UnitBin(BigDecimal.valueOf(level, 2), units[level], wrong[level]));
            }
        }
        return bins;
    }

    private static double trueRisk(BigDecimal threshold) {
        int from = threshold.movePointRight(2).intValueExact();
        double risk = 0;
        for (int level = from; level < LEVELS; level++) {
            risk += wrongShare(level) / LEVELS;
        }
        return risk;
    }

    private static double wrongShare(int level) {
        return WRONG_SLOPE * (LEVELS - 1 - level) / (LEVELS - 1);
    }

    private static double choose(int n, int k) {
        double result = 1;
        for (int i = 0; i < k; i++) {
            result = result * (n - i) / (i + 1);
        }
        return result;
    }

    private static UnitBin bin(String lowest, int units, int wrong) {
        return new UnitBin(new BigDecimal(lowest), units, wrong);
    }
}
