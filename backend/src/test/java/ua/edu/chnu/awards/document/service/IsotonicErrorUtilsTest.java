package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.document.dto.ErrorStep;
import ua.edu.chnu.awards.document.service.LearnThenTestUtils.UnitBin;

class IsotonicErrorUtilsTest {

    private static final int RUNS = 500;
    private static final int BINS = 30;

    @Test
    void ac1_bins_already_falling_stay_one_step_each() {
        List<ErrorStep> steps = IsotonicErrorUtils.fit(List.of(bin("0.20", 4, 3), bin("0.50", 4, 1),
            bin("0.90", 10, 0)));

        assertThat(steps).extracting(ErrorStep::from)
            .containsExactly(new BigDecimal("0.20"), new BigDecimal("0.50"), new BigDecimal("0.90"));
        assertThat(steps.get(0).error()).isEqualTo(0.75);
    }

    @Test
    void ac1_a_rising_pair_is_pooled_with_the_weighted_share() {
        List<ErrorStep> steps = IsotonicErrorUtils.fit(List.of(bin("0.90", 10, 0), bin("0.30", 2, 1),
            bin("0.40", 2, 2), bin("0.10", 1, 1)));

        assertThat(steps).extracting(ErrorStep::from)
            .containsExactly(new BigDecimal("0.10"), new BigDecimal("0.30"), new BigDecimal("0.90"));
        ErrorStep pooled = steps.get(1);
        assertThat(pooled.units()).isEqualTo(4);
        assertThat(pooled.wrong()).isEqualTo(3);
        assertThat(pooled.error()).isEqualTo(0.75);
    }

    @Test
    void ac2_equal_shares_next_to_each_other_form_one_step() {
        List<ErrorStep> steps = IsotonicErrorUtils.fit(List.of(bin("0.00", 1, 1), bin("0.05", 2, 2),
            bin("0.50", 2, 1), bin("0.60", 4, 2)));

        assertThat(steps).extracting(ErrorStep::from)
            .containsExactly(new BigDecimal("0.00"), new BigDecimal("0.50"));
    }

    @Test
    void ac1_the_fit_falls_strictly_keeps_every_document_and_ignores_empty_bins() {
        Random random = new Random(7);
        for (int run = 0; run < RUNS; run++) {
            List<UnitBin> bins = new ArrayList<>();
            int units = 0;
            int wrong = 0;
            for (int i = 0; i < BINS; i++) {
                int n = random.nextInt(4);
                int w = n == 0 ? 0 : random.nextInt(n + 1);
                bins.add(bin(BigDecimal.valueOf(i, 2).toPlainString(), n, w));
                units += n;
                wrong += w;
            }

            List<ErrorStep> steps = IsotonicErrorUtils.fit(bins);

            assertThat(steps.stream().mapToInt(ErrorStep::units).sum()).isEqualTo(units);
            assertThat(steps.stream().mapToInt(ErrorStep::wrong).sum()).isEqualTo(wrong);
            for (int i = 1; i < steps.size(); i++) {
                assertThat(steps.get(i).error()).isLessThan(steps.get(i - 1).error());
                assertThat(steps.get(i).from()).isGreaterThan(steps.get(i - 1).from());
            }
        }
    }

    @Test
    void ac3_no_bins_give_no_steps() {
        assertThat(IsotonicErrorUtils.fit(List.of())).isEmpty();
        assertThat(IsotonicErrorUtils.fit(List.of(bin("0.50", 0, 0)))).isEmpty();
    }

    private static UnitBin bin(String lowest, int units, int wrong) {
        return new UnitBin(new BigDecimal(lowest), units, wrong);
    }
}
