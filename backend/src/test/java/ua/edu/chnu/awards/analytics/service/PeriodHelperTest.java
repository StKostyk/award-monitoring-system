package ua.edu.chnu.awards.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.award.dto.YearRange;

class PeriodHelperTest {

    private static final double TOLERANCE = 1e-12;

    @Test
    void ac1_theCurrentYearCountsUpToToday() {
        double elapsed = 4 + 292.0 / 365;

        assertThat(PeriodHelper.currentShare(new YearRange(2022, 2026), LocalDate.of(2026, 10, 19)))
            .isCloseTo(elapsed / (elapsed + 5), within(TOLERANCE));
    }

    @Test
    void ac1_aPastPeriodHasHalfTheTime() {
        assertThat(PeriodHelper.currentShare(new YearRange(2019, 2023), LocalDate.of(2026, 1, 1))).isEqualTo(0.5);
    }

    @Test
    void ac1_laterYearsCountAsNoTime() {
        double elapsed = 1.0 / 365;

        assertThat(PeriodHelper.currentShare(new YearRange(2026, 2027), LocalDate.of(2026, 1, 1)))
            .isCloseTo(elapsed / (elapsed + 2), within(TOLERANCE));
    }
}
