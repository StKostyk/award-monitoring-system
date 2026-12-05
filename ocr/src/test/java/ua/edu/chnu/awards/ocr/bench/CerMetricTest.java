package ua.edu.chnu.awards.ocr.bench;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import java.util.List;

import org.junit.jupiter.api.Test;

class CerMetricTest {

    @Test
    void ac15_identical_texts_have_no_error_whatever_the_whitespace() {
        assertThat(CerMetric.cer("ПОЧЕСНА  ГРАМОТА\nМОН", "ПОЧЕСНА ГРАМОТА\f МОН ")).isZero();
    }

    @Test
    void ac15_counts_substitutions_insertions_and_deletions_per_truth_character() {
        assertThat(CerMetric.cer("абвгд", "абвгд")).isZero();
        assertThat(CerMetric.cer("абвгд", "абвгe")).isEqualTo(0.2);
        assertThat(CerMetric.cer("абвгд", "абгд")).isEqualTo(0.2);
        assertThat(CerMetric.cer("абвгд", "абвггд")).isEqualTo(0.2);
        assertThat(CerMetric.cer("", "")).isZero();
        assertThat(CerMetric.cer("", "x")).isEqualTo(1);
    }

    @Test
    void ac15_decomposed_letters_quotes_and_dashes_are_folded() {
        String decomposed = Normalizer.normalize("Їжакові", Normalizer.Form.NFD);

        assertThat(CerMetric.cer("Їжакові", decomposed)).isZero();
        assertThat(CerMetric.cer("Федьковича \"ЧНУ\" - 2024", "Федьковича «ЧНУ» — 2024")).isZero();
        assertThat(CerMetric.normalise("м’який")).isEqualTo("м'який");
    }

    @Test
    void ac15_median_and_percentile_use_the_nearest_rank() {
        List<Double> values = List.of(5.0, 1.0, 3.0, 2.0, 4.0);

        assertThat(CerMetric.median(values)).isEqualTo(3.0);
        assertThat(CerMetric.percentile(values, 95)).isEqualTo(5.0);
        assertThat(CerMetric.percentile(values, 0)).isEqualTo(1.0);
        assertThat(CerMetric.median(List.of())).isZero();
    }
}
