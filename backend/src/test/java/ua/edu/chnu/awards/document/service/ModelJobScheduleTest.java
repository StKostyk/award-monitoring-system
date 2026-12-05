package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.scheduling.support.CronExpression;

class ModelJobScheduleTest {

    private static final ZoneId KYIV = ZoneId.of("Europe/Kyiv");

    private static final String CALIBRATION_CRON = "0 0 5 * * *";

    private static final String DUPLICATE_FIT_CRON = "0 30 5 * * MON";

    private static final int RUNS = 3;

    @ParameterizedTest
    @ValueSource(strings = {"2027-03-27", "2027-10-30"})
    void d11_the_threshold_job_runs_once_a_night_at_five_across_the_clock_change(LocalDate from) {
        List<ZonedDateTime> runs = runs(CALIBRATION_CRON, from);

        assertThat(runs).extracting(ZonedDateTime::toLocalDate)
            .containsExactly(from, from.plusDays(1), from.plusDays(2));
        assertThat(runs).extracting(ZonedDateTime::toLocalTime).containsOnly(LocalTime.of(5, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2027-03-27", "2027-10-30"})
    void d11_the_duplicate_fit_runs_once_a_week_on_monday_across_the_clock_change(LocalDate from) {
        List<ZonedDateTime> runs = runs(DUPLICATE_FIT_CRON, from);
        LocalDate monday = from.with(TemporalAdjusters.next(DayOfWeek.MONDAY));

        assertThat(runs).extracting(ZonedDateTime::toLocalDate)
            .containsExactly(monday, monday.plusWeeks(1), monday.plusWeeks(2));
        assertThat(runs).extracting(ZonedDateTime::toLocalTime).containsOnly(LocalTime.of(5, 30));
    }

    private static List<ZonedDateTime> runs(String cron, LocalDate from) {
        CronExpression expression = CronExpression.parse(cron);
        ZonedDateTime cursor = from.atStartOfDay(KYIV);
        List<ZonedDateTime> runs = new ArrayList<>();
        for (int run = 0; run < RUNS; run++) {
            cursor = expression.next(cursor);
            runs.add(cursor);
        }
        return runs;
    }
}
