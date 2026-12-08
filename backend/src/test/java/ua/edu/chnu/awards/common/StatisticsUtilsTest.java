package ua.edu.chnu.awards.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

class StatisticsUtilsTest {

    private static final double TOLERANCE = 1e-12;

    @Test
    void binomialCdfMatchesTheExactSum() {
        assertThat(StatisticsUtils.binomialCdf(3, 10, 0.5)).isCloseTo(0.171875, within(TOLERANCE));
        assertThat(StatisticsUtils.binomialCdf(0, 186, 0.02)).isCloseTo(Math.pow(0.98, 186), within(TOLERANCE));
        double exact = 0;
        for (int i = 0; i <= 2; i++) {
            exact += choose(10, i) * Math.pow(0.3, i) * Math.pow(0.7, 10 - i);
        }
        assertThat(StatisticsUtils.binomialCdf(2, 10, 0.3)).isCloseTo(exact, within(TOLERANCE));
    }

    @Test
    void binomialCdfBounds() {
        assertThat(StatisticsUtils.binomialCdf(-1, 10, 0.5)).isZero();
        assertThat(StatisticsUtils.binomialCdf(10, 10, 0.5)).isEqualTo(1.0);
        assertThat(StatisticsUtils.binomialCdf(5, 5, 0.3)).isEqualTo(1.0);
    }

    @Test
    void binomialCdfStaysFiniteForLargeCounts() {
        assertThat(StatisticsUtils.binomialCdf(5000, 10_000, 0.5)).isCloseTo(0.5039893, within(1e-6));
    }

    @Test
    void clopperPearsonUpperMatchesTheBetaQuantile() {
        assertThat(StatisticsUtils.clopperPearsonUpper(0, 10, 0.9)).isCloseTo(0.2056717652757185, within(1e-9));
        assertThat(StatisticsUtils.clopperPearsonUpper(1, 10, 0.9)).isCloseTo(0.33684772330672474, within(1e-9));
        assertThat(StatisticsUtils.clopperPearsonUpper(2, 200, 0.9)).isCloseTo(0.026391350211231443,
            within(1e-9));
    }

    @Test
    void clopperPearsonUpperIsOneWhenEveryTrialFailed() {
        assertThat(StatisticsUtils.clopperPearsonUpper(5, 5, 0.9)).isEqualTo(1.0);
    }

    @Test
    void clopperPearsonUpperRefusesNoTrials() {
        assertThatThrownBy(() -> StatisticsUtils.clopperPearsonUpper(0, 0, 0.9))
            .isInstanceOf(IllegalArgumentException.class);
    }

    private static double choose(int n, int k) {
        double result = 1;
        for (int i = 1; i <= k; i++) {
            result = result * (n - k + i) / i;
        }
        return result;
    }
}
