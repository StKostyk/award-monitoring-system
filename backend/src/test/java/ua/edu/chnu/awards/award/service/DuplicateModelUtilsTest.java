package ua.edu.chnu.awards.award.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import ua.edu.chnu.awards.award.dto.DuplicateFit;
import ua.edu.chnu.awards.award.dto.DuplicateParameters;
import ua.edu.chnu.awards.award.service.DuplicateModelUtils.Fit;
import ua.edu.chnu.awards.award.service.DuplicateModelUtils.Pattern;

class DuplicateModelUtilsTest {

    private static final double MATCH = 0.5;
    static final int PAIRS = 3000;
    private static final double[] WEIGHTS = {0.2, 0.3, 0.5};
    private static final double[][][] THETA = {
        {{0.85, 0.12, 0.02, 0.01}, {0.6, 0.3, 0.05, 0.05}, {0.05, 0.2, 0.35, 0.4}},
        {{0.6, 0.3, 0.05, 0.05}, {0.02, 0.03, 0.4, 0.55}, {0.01, 0.02, 0.17, 0.8}},
        {{0.8, 0.05, 0.05, 0.1}, {0.7, 0.05, 0.05, 0.2}, {0.2, 0.1, 0.5, 0.2}},
        {{0.9, 0.1}, {0.85, 0.15}, {0.3, 0.7}},
        {{0.4, 0.6}, {0.01, 0.99}, {0.01, 0.99}},
    };

    private final DuplicateParameters shipped = new DuplicateModel(mock(DuplicateModelStore.class),
        new ObjectMapper()).shipped().parameters();

    @Test
    void ac6_2_em_recovers_the_simulated_classes_with_the_duplicate_class_first() {
        Fit fit = DuplicateModelUtils.fit(simulated(new Random(20_261_204L)));

        assertThat(fit.pairs()).isEqualTo(PAIRS);
        assertThat(fit.iterations()).isBetween(1, DuplicateModelUtils.MAX_ITERATIONS);
        assertThat(fit.parameters().classes()).containsExactly("D", "S", "U");
        assertThat(fit.parameters().weights().get(0)).isCloseTo(WEIGHTS[0], within(0.05));
        assertThat(fit.parameters().theta().get("title").get(0).get(0))
            .isGreaterThan(fit.parameters().theta().get("title").get(2).get(0));
        assertThat(fit.parameters().weights().stream().mapToDouble(Double::doubleValue).sum())
            .isCloseTo(1, within(1e-9));
    }

    @Test
    void ac6_2_the_same_event_another_year_stays_below_and_a_date_typo_reaches_the_match() {
        assertThat(DuplicateModelUtils.probability(shipped, List.of(0, 3, 0, 0, 1))).isLessThan(MATCH);
        assertThat(DuplicateModelUtils.probability(shipped, List.of(0, 1, 0, 0, 1))).isGreaterThanOrEqualTo(MATCH);
        assertThat(DuplicateModelUtils.probability(shipped, List.of(0, 1, 3, 0, 0))).isGreaterThanOrEqualTo(MATCH);
        assertThat(DuplicateModelUtils.probability(shipped, List.of(3, 3, 2, 1, 1))).isLessThan(0.01);
    }

    @Test
    void ac6_3_a_fit_whose_duplicate_class_is_not_close_in_title_and_date_is_refused() {
        DuplicateParameters swapped = new DuplicateParameters(shipped.classes(),
            List.of(shipped.weights().get(2), shipped.weights().get(1), shipped.weights().get(0)),
            reversed(shipped.theta()));
        DuplicateParameters dominant = new DuplicateParameters(shipped.classes(), List.of(0.8, 0.1, 0.1),
            shipped.theta());

        assertThat(DuplicateModelUtils.plausible(shipped)).isTrue();
        assertThat(DuplicateModelUtils.plausible(DuplicateModelUtils.fit(simulated(new Random(7L))).parameters()))
            .isTrue();
        assertThat(DuplicateModelUtils.plausible(swapped)).isFalse();
        assertThat(DuplicateModelUtils.plausible(dominant)).isFalse();
    }

    @Test
    void ac19_1_random_starts_are_reproducible_with_the_seed() {
        List<Pattern> patterns = simulated(new Random(11L));

        Fit first = DuplicateModelUtils.fit(patterns, 4, 3L);
        Fit again = DuplicateModelUtils.fit(patterns, 4, 3L);

        assertThat(again.parameters()).isEqualTo(first.parameters());
        assertThat(again.logLikelihood()).isEqualTo(first.logLikelihood());
    }

    @Test
    void ac19_3_the_best_passing_start_is_kept() {
        List<Pattern> patterns = simulated(new Random(5L));

        Fit heuristic = DuplicateModelUtils.fit(patterns, 0, 1L);
        Fit best = DuplicateModelUtils.fit(patterns, 6, 1L);

        assertThat(DuplicateModelUtils.plausible(heuristic.parameters())).isTrue();
        assertThat(DuplicateModelUtils.plausible(best.parameters())).isTrue();
        assertThat(best.logLikelihood()).isGreaterThanOrEqualTo(heuristic.logLikelihood());
        assertThat(DuplicateModelUtils.fit(patterns).parameters()).isEqualTo(
            DuplicateModelUtils.fit(patterns, DuplicateModelUtils.STARTS, DuplicateModelUtils.START_SEED).parameters());
    }

    @Test
    void ac6_3_the_shipped_fit_carries_its_counts() {
        DuplicateFit fit = new DuplicateModel(mock(DuplicateModelStore.class), new ObjectMapper()).shipped();

        assertThat(fit.source()).isEqualTo(DuplicateFit.SHIPPED);
        assertThat(fit.pairs()).isPositive();
        assertThat(fit.iterations()).isZero();
        assertThat(fit.logLikelihood()).isNull();
        assertThat(fit.matchShare().doubleValue()).isCloseTo(shipped.weights().get(0), within(1e-5));
        assertThat(shipped.theta()).containsOnlyKeys(DuplicateModelUtils.FIELDS);
    }

    static List<Pattern> simulated(Random random) {
        Map<List<Integer>, Long> counts = new HashMap<>();
        for (int i = 0; i < PAIRS; i++) {
            int c = draw(random, WEIGHTS);
            List<Integer> levels = new ArrayList<>();
            for (double[][] field : THETA) {
                levels.add(draw(random, field[c]));
            }
            counts.merge(levels, 1L, Long::sum);
        }
        return counts.entrySet().stream().map(e -> new Pattern(e.getKey(), e.getValue())).toList();
    }

    private static Map<String, List<List<Double>>> reversed(Map<String, List<List<Double>>> theta) {
        Map<String, List<List<Double>>> result = new HashMap<>();
        theta.forEach((field, rows) -> result.put(field, List.of(rows.get(2), rows.get(1), rows.get(0))));
        return result;
    }

    private static int draw(Random random, double[] probabilities) {
        double u = random.nextDouble();
        double sum = 0;
        for (int i = 0; i < probabilities.length; i++) {
            sum += probabilities[i];
            if (u < sum) {
                return i;
            }
        }
        return probabilities.length - 1;
    }
}
