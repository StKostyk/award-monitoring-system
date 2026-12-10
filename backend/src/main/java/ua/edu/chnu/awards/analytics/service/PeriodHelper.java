package ua.edu.chnu.awards.analytics.service;

import java.time.LocalDate;
import java.util.Map;
import java.util.function.IntUnaryOperator;

import org.springframework.http.HttpStatus;

import ua.edu.chnu.awards.award.dto.YearRange;
import ua.edu.chnu.awards.common.web.ApiProblemException;

/**
 * Resolves the requested period of calendar years of the analytics.
 */
final class PeriodHelper {

    private static final int DEFAULT_YEARS = 5;
    private static final String FROM = "from";
    private static final String TO = "to";
    private static final String COMPARE_FROM = "compareFrom";
    private static final String COMPARE_TO = "compareTo";
    private static final String INVALID = "invalid-parameter";

    private PeriodHelper() {
    }

    /**
     * Checks the requested years and fills in the defaults: the last five years up to the current one.
     *
     * @param from        first calendar year, or null for four years before the last
     * @param to          last calendar year, or null for the current year
     * @param currentYear the current Kyiv year
     * @return the period
     * @throws ApiProblemException 400 {@code invalid-parameter} naming {@code from} or {@code to}
     */
    static YearRange resolve(Integer from, Integer to, int currentYear) {
        return resolve(from, to, currentYear, last -> last - DEFAULT_YEARS + 1);
    }

    /**
     * Checks the requested years and fills in the defaults.
     *
     * @param from         first calendar year, or null
     * @param to           last calendar year, or null for the current year
     * @param currentYear  the current Kyiv year
     * @param defaultFirst the first year when none was given, from the last year
     * @return the period
     * @throws ApiProblemException 400 {@code invalid-parameter} naming {@code from} or {@code to}
     */
    static YearRange resolve(Integer from, Integer to, int currentYear, IntUnaryOperator defaultFirst) {
        YearRange.requireYear(from, FROM);
        YearRange.requireYear(to, TO);
        int last = to == null ? currentYear : to;
        int first = from == null ? defaultFirst.applyAsInt(last) : from;
        if (first > last) {
            throw invalid("The first year must not lie after the last year " + last, FROM);
        }
        return new YearRange(first, last);
    }

    /**
     * The years the period is compared with: by default the previous period of the same length, otherwise the chosen
     * years, which may differ in length but must not overlap the period.
     *
     * @param period      the calendar years
     * @param compareFrom first compared year, or null for the default
     * @param compareTo   last compared year, or null for the default
     * @return the compared years
     * @throws ApiProblemException 400 {@code invalid-parameter} naming {@code compareFrom} or {@code compareTo}
     */
    static YearRange comparison(YearRange period, Integer compareFrom, Integer compareTo) {
        if (compareFrom == null && compareTo == null) {
            return period.previous();
        }
        if (compareFrom == null || compareTo == null) {
            throw invalid("Give both compared years or neither", compareFrom == null ? COMPARE_FROM : COMPARE_TO);
        }
        return chosen(period, compareFrom, compareTo);
    }

    private static YearRange chosen(YearRange period, int compareFrom, int compareTo) {
        YearRange.requireYear(compareFrom, COMPARE_FROM);
        YearRange.requireYear(compareTo, COMPARE_TO);
        if (compareFrom > compareTo) {
            throw invalid("The first compared year must not lie after the last compared year " + compareTo,
                COMPARE_FROM);
        }
        if (compareFrom <= period.to() && compareTo >= period.from()) {
            throw invalid("The compared years must not overlap the period " + period.from() + "-" + period.to(),
                COMPARE_FROM);
        }
        return new YearRange(compareFrom, compareTo);
    }

    /**
     * The period's share of the time of the period and the previous period of the same length, counting the current
     * year up to today and later years as no time; 1/2 for a period in the past.
     *
     * @param period the calendar years
     * @param today  the current Kyiv date
     * @return the share, between 0 and 1/2
     */
    static double currentShare(YearRange period, LocalDate today) {
        return share(period, period.previous(), today);
    }

    /**
     * The period's share of the time of the period and the compared years, counting the current year up to today
     * and later years as no time; the lengths may differ.
     *
     * @param period  the calendar years
     * @param compare the compared years
     * @param today   the current Kyiv date
     * @return the share, between 0 and 1; 0 when neither has any time yet
     */
    static double share(YearRange period, YearRange compare, LocalDate today) {
        double current = elapsed(period, today);
        double total = current + elapsed(compare, today);
        return total == 0 ? 0 : current / total;
    }

    private static ApiProblemException invalid(String detail, String parameter) {
        return new ApiProblemException(HttpStatus.BAD_REQUEST, INVALID, detail, Map.of("parameter", parameter));
    }

    private static double elapsed(YearRange range, LocalDate today) {
        double elapsed = 0;
        for (int year = range.from(); year <= range.to(); year++) {
            if (year < today.getYear()) {
                elapsed++;
            } else if (year == today.getYear()) {
                elapsed += (double) today.getDayOfYear() / today.lengthOfYear();
            }
        }
        return elapsed;
    }
}
