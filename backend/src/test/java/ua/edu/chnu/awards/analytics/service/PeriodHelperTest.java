package ua.edu.chnu.awards.analytics.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.award.dto.YearRange;
import ua.edu.chnu.awards.common.web.ApiProblemException;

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

    @Test
    void ac9_2_25_withoutAChoiceTheComparisonIsThePreviousPeriodOfTheSameLength() {
        assertThat(PeriodHelper.comparison(new YearRange(2022, 2026), null, null)).isEqualTo(new YearRange(2017, 2021));
    }

    @Test
    void ac9_2_25_aChosenPeriodOrYearIsTakenAsItIs() {
        YearRange period = new YearRange(2022, 2026);

        assertThat(PeriodHelper.comparison(period, 2015, 2018)).isEqualTo(new YearRange(2015, 2018));
        assertThat(PeriodHelper.comparison(period, 2019, 2019)).isEqualTo(new YearRange(2019, 2019));
    }

    @Test
    void ac9_2_25_aHalfChoiceAReversedOrAnOverlappingComparisonIsRefusedNamingTheParameter() {
        YearRange period = new YearRange(2022, 2026);

        assertParameter(() -> PeriodHelper.comparison(period, 2018, null), "compareTo");
        assertParameter(() -> PeriodHelper.comparison(period, null, 2018), "compareFrom");
        assertParameter(() -> PeriodHelper.comparison(period, 2019, 2017), "compareFrom");
        assertParameter(() -> PeriodHelper.comparison(period, 2020, 2022), "compareFrom");
        assertParameter(() -> PeriodHelper.comparison(period, 1900, 1901), "compareFrom");
    }

    @Test
    void ac9_2_25_unequalPeriodsShareTheTimeByTheirElapsedYears() {
        LocalDate today = LocalDate.of(2026, 1, 1);

        assertThat(PeriodHelper.share(new YearRange(2021, 2025), new YearRange(2020, 2020), today))
            .isCloseTo(5.0 / 6, within(TOLERANCE));
        assertThat(PeriodHelper.share(new YearRange(2019, 2023), new YearRange(2014, 2018), today)).isEqualTo(0.5);
        assertThat(PeriodHelper.share(new YearRange(2030, 2031), new YearRange(2032, 2033), today)).isZero();
    }

    private static void assertParameter(Runnable call, String parameter) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiProblemException.class,
            problem -> assertThat(problem.getProperties()).containsEntry("parameter", parameter));
    }
}
