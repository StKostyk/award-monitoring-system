package ua.edu.chnu.awards.document.service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Whether a recipient's surname appears in a read document, allowing for declension: the surname minus its last
 * two letters, never shorter than four letters, must start a word of the text (AC-4.2).
 */
public final class RecipientNameUtils {

    private static final int SHORTEST_STEM = 4;
    private static final int ENDING = 2;

    private RecipientNameUtils() {
    }

    /**
     * Looks for the surname in the texts.
     *
     * @param surname the recipient's surname; null or blank answers empty
     * @param texts   the recognised texts; null entries are ignored
     * @return true when a text names the recipient, false when none does, empty without a text or a surname
     */
    public static Optional<Boolean> named(String surname, List<String> texts) {
        List<String> read = texts.stream().filter(Objects::nonNull).filter(text -> !text.isBlank()).toList();
        String folded = SimilarityUtils.normalise(surname);
        if (read.isEmpty() || folded.isEmpty()) {
            return Optional.empty();
        }
        Pattern start = Pattern.compile("(?<![\\p{L}'])" + Pattern.quote(stem(folded)));
        return Optional.of(read.stream().map(SimilarityUtils::normalise)
            .anyMatch(text -> start.matcher(text).find()));
    }

    /**
     * The part of a folded surname every declined form starts with.
     *
     * @param folded the surname after {@link SimilarityUtils#normalise(String)}
     * @return the stem
     */
    static String stem(String folded) {
        int length = Math.max(Math.min(SHORTEST_STEM, folded.length()), folded.length() - ENDING);
        return folded.substring(0, length);
    }
}
