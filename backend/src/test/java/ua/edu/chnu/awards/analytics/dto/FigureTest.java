package ua.edu.chnu.awards.analytics.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class FigureTest {

    @Test
    void ac9_2_25_periodsOfTheSameLengthCompareTheirCounts() {
        Figure figure = Figure.of(15, 10, 5, 5);

        assertThat(figure).isEqualTo(Figure.of(15, 10));
        assertThat(figure.deltaPercent()).isEqualByComparingTo(new BigDecimal("50.0"));
    }

    @Test
    void ac9_2_25_periodsOfDifferentLengthsCompareTheirPerYearRates() {
        Figure figure = Figure.of(10, 4, 5, 1);

        assertThat(figure.current()).isEqualTo(10);
        assertThat(figure.previous()).isEqualTo(4);
        assertThat(figure.delta()).isEqualTo(-10);
        assertThat(figure.deltaPercent()).isEqualByComparingTo(new BigDecimal("-50.0"));
    }

    @Test
    void ac9_2_25_withoutAnyAwardInTheComparisonThereIsNoPercent() {
        assertThat(Figure.of(3, 0, 2, 4).deltaPercent()).isNull();
    }
}
