package ua.edu.chnu.awards.document.service;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dates as certificates write them: {@code 15.03.2024}, {@code 15 березня 2024 р.}, {@code «15» березня 2024 року}
 * and {@code March 15, 2024}; a range gives its last day, a year alone no date (AC-3.2).
 */
public final class CertificateDateUtils {

    private static final List<String> MONTHS_UK = List.of("січня", "лютого", "березня", "квітня", "травня", "червня",
        "липня", "серпня", "вересня", "жовтня", "листопада", "грудня");
    private static final List<String> MONTHS_EN = List.of("january", "february", "march", "april", "may", "june",
        "july", "august", "september", "october", "november", "december");
    private static final Pattern NUMERIC = Pattern.compile("(?<!\\d)(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})(?!\\d)");
    private static final Pattern UKRAINIAN = Pattern.compile(
        "(?<!\\d)(\\d{1,2})\\s+(" + String.join("|", MONTHS_UK) + ")\\s+(\\d{4})(?!\\d)");
    private static final Pattern ENGLISH = Pattern.compile(
        "(" + String.join("|", MONTHS_EN) + ")\\s+(\\d{1,2}),?\\s+(\\d{4})(?!\\d)");

    private static final int FIRST = 1;
    private static final int SECOND = 2;
    private static final int YEAR = 3;

    private CertificateDateUtils() {
    }

    /**
     * The last valid date of a line within the given bounds.
     *
     * @param line     the recognised line
     * @param earliest the first date that counts
     * @param latest   the last date that counts
     * @return the date, empty when the line holds none in the bounds
     */
    public static Optional<LocalDate> last(String line, LocalDate earliest, LocalDate latest) {
        String text = SimilarityUtils.normalise(line);
        List<Found> found = new ArrayList<>();
        collect(found, NUMERIC.matcher(text), false);
        collect(found, UKRAINIAN.matcher(text), true);
        Matcher english = ENGLISH.matcher(text);
        while (english.find()) {
            date(english.group(YEAR), MONTHS_EN.indexOf(english.group(FIRST)) + 1, english.group(SECOND))
                .ifPresent(date -> found.add(new Found(english.start(), date)));
        }
        return found.stream()
            .filter(candidate -> !candidate.date().isBefore(earliest) && !candidate.date().isAfter(latest))
            .max(Comparator.comparingInt(Found::position))
            .map(Found::date);
    }

    private static void collect(List<Found> found, Matcher matcher, boolean named) {
        while (matcher.find()) {
            String month = matcher.group(SECOND);
            int number = named ? MONTHS_UK.indexOf(month) + 1 : Integer.parseInt(month);
            date(matcher.group(YEAR), number, matcher.group(FIRST))
                .ifPresent(date -> found.add(new Found(matcher.start(), date)));
        }
    }

    private static Optional<LocalDate> date(String year, int month, String day) {
        try {
            return Optional.of(LocalDate.of(Integer.parseInt(year), month, Integer.parseInt(day)));
        } catch (DateTimeException e) {
            return Optional.empty();
        }
    }

    private record Found(int position, LocalDate date) {
    }
}
