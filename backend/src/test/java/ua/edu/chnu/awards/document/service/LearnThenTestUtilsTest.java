package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntToDoubleFunction;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.document.dto.RiskCurvePoint;
import ua.edu.chnu.awards.document.service.LearnThenTestUtils.Computation;
import ua.edu.chnu.awards.document.service.LearnThenTestUtils.UnitBin;

class LearnThenTestUtilsTest {

    private static final double EPSILON = 0.02;
    private static final double DELTA = 0.10;
    private static final int RUNS = 10_000;
    private static final int CALIBRATION_UNITS = 500;
    private static final int CONDITIONAL_RUNS = 2_000;
    private static final int CONDITIONAL_UNITS = 3_000;
    private static final int CLIFF = 70;
    private static final double CLEAN_SHARE = 0.002;
    private static final double DIRTY_SHARE = 0.4;
    private static final int LEVELS = 101;
    private static final double WRONG_SLOPE = 0.3;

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
    void ac1_no_threshold_when_the_first_test_fails() {
        Computation result = LearnThenTestUtils.compute(List.of(bin("1.00", 5, 0), bin("0.99", 10, 3),
            bin("0.40", 10, 5)), EPSILON, DELTA);

        assertThat(result.found()).isFalse();
        assertThat(result.threshold()).isNull();
        assertThat(result.errors()).isZero();
        assertThat(result.curve()).hasSize(1);
    }

    @Test
    void ac1_without_units_no_threshold_is_found() {
        Computation result = LearnThenTestUtils.compute(List.of(), EPSILON, DELTA);

        assertThat(result.found()).isFalse();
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
            if (!result.found()) {
                continue;
            }
            passing++;
            if (trueRisk(result.threshold()) > EPSILON) {
                violations++;
            }
        }
        double interval = 3 * Math.sqrt(DELTA * (1 - DELTA) / RUNS);

        assertThat((double) violations / RUNS).isLessThanOrEqualTo(DELTA + interval);
        assertThat(passing).as("the walk passes thresholds below 1").isGreaterThan(RUNS / 2);
    }

    @Test
    void ac1_the_conditional_walk_chooses_the_most_lenient_threshold_within_epsilon_among_matching() {
        List<UnitBin> bins = List.of(bin("0.99", 3000, 10), bin("0.60", 500, 100));

        Computation result = LearnThenTestUtils.computeConditional(bins, EPSILON, DELTA);

        assertThat(result.threshold()).isEqualByComparingTo("0.61");
        assertThat(result.units()).isEqualTo(3500);
        assertThat(result.errors()).isEqualTo(10);
        assertThat(result.curve()).hasSize(LearnThenTestUtils.GRID);
        RiskCurvePoint failing = result.curve().stream()
            .filter(point -> point.threshold().compareTo(new BigDecimal("0.60")) == 0).findFirst().orElseThrow();
        assertThat(failing.units()).isEqualTo(3500);
        assertThat(failing.errors()).isEqualTo(110);
        assertThat(failing.pValue()).isGreaterThan(DELTA / LearnThenTestUtils.GRID);
    }

    @Test
    void ac1_the_conditional_walk_tests_each_threshold_at_delta_over_the_grid() {
        Computation tooFew = LearnThenTestUtils.computeConditional(List.of(bin("0.99", 200, 0)), EPSILON, DELTA);
        Computation enough = LearnThenTestUtils.computeConditional(List.of(bin("0.99", 400, 0)), EPSILON, DELTA);

        assertThat(tooFew.curve().getFirst().pValue()).isBetween(DELTA / LearnThenTestUtils.GRID, DELTA);
        assertThat(tooFew.found()).isFalse();
        assertThat(tooFew.errors()).isZero();
        assertThat(enough.threshold()).isEqualByComparingTo("0.50");
    }

    @Test
    void ac1_the_conditional_walk_does_not_stop_at_a_failing_strict_threshold() {
        List<UnitBin> bins = List.of(bin("0.99", 5, 3), bin("0.80", 3000, 0));

        Computation conditional = LearnThenTestUtils.computeConditional(bins, EPSILON, DELTA);

        assertThat(conditional.threshold()).isEqualByComparingTo("0.50");
        assertThat(conditional.errors()).isEqualTo(3);
        assertThat(conditional.curve().getFirst().pValue()).isGreaterThan(DELTA);
    }

    @Test
    void ac3_the_conditional_risk_stays_within_epsilon_with_probability_one_minus_delta() {
        Random random = new Random(20_261_208L);
        int violations = 0;
        int passing = 0;
        for (int run = 0; run < CONDITIONAL_RUNS; run++) {
            Computation result = LearnThenTestUtils.computeConditional(
                sample(random, CONDITIONAL_UNITS, LearnThenTestUtilsTest::cliffShare), EPSILON, DELTA);
            if (!result.found()) {
                continue;
            }
            passing++;
            if (trueConditionalRisk(result.threshold()) > EPSILON) {
                violations++;
            }
        }
        double interval = 3 * Math.sqrt(DELTA * (1 - DELTA) / CONDITIONAL_RUNS);

        assertThat((double) violations / CONDITIONAL_RUNS).isLessThanOrEqualTo(DELTA + interval);
        assertThat(passing).as("the walk passes thresholds below 1").isGreaterThan(CONDITIONAL_RUNS / 2);
    }

    private static List<UnitBin> sample(Random random) {
        return sample(random, CALIBRATION_UNITS, LearnThenTestUtilsTest::wrongShare);
    }

    private static List<UnitBin> sample(Random random, int size, IntToDoubleFunction share) {
        int[] units = new int[LEVELS];
        int[] wrong = new int[LEVELS];
        for (int i = 0; i < size; i++) {
            int level = random.nextInt(LEVELS);
            units[level]++;
            if (random.nextDouble() < share.applyAsDouble(level)) {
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

    private static double trueConditionalRisk(BigDecimal threshold) {
        int from = threshold.movePointRight(2).intValueExact();
        double risk = 0;
        for (int level = from; level < LEVELS; level++) {
            risk += cliffShare(level);
        }
        return risk / (LEVELS - from);
    }

    private static double cliffShare(int level) {
        return level >= CLIFF ? CLEAN_SHARE : DIRTY_SHARE;
    }

    private static double wrongShare(int level) {
        return WRONG_SLOPE * (LEVELS - 1 - level) / (LEVELS - 1);
    }

    private static UnitBin bin(String lowest, int units, int wrong) {
        return new UnitBin(new BigDecimal(lowest), units, wrong);
    }
}
