package ua.edu.chnu.awards.document.service;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The kind line of a certificate («Почесна грамота», «Подяка», «Diploma» and the like), found by similarity after
 * Latin letters that look like Cyrillic ones are folded for the Ukrainian kinds (AC-3.1, AC-3.5), a kind word guessed
 * from a script-font misreading (AC-2.1 of Feature 3.3) and the lines of a stamp (AC-2.2 of Feature 3.3).
 */
public final class CertificateKindUtils {

    private static final List<String> KINDS = List.of("почесна грамота", "похвальна грамота", "похвальний лист",
        "грамота", "подяка", "диплом", "сертифікат", "свідоцтво", "посвідчення", "відзнака", "certificate", "diploma",
        "letter of appreciation");
    private static final Map<String, String> TRANSLITERATED = Map.of("dyplom", "диплом");
    private static final List<String> MODIFIERS = List.of("почесна", "похвальна", "похвальний");
    private static final List<String> NOT_TITLES = List.of("нагороджу", "висловлю", "оголошу", "is awarded",
        "awarded", "presented", "у ", "в ", "за ", "зі ");
    private static final String AWARD_VERB = "ороджу";
    private static final List<String> COUNTRIES = List.of("україна", "ukraine");
    private static final Pattern NOT_LETTER_OR_SPACE = Pattern.compile("[^\\p{L}\\s]");
    private static final Pattern TRAILING_MARKS = Pattern.compile("[^\\p{L}\\p{N}]+$");
    private static final Pattern STRAY_START = Pattern.compile("^\\S\\s+");
    private static final double MIN_LETTER_SHARE = 0.8;
    private static final int MIN_TITLE_WORD = 4;
    private static final List<String> KIND_WORDS = List.of("грамота", "диплом", "подяка", "сертифікат", "посвідчення",
        "відзнака");
    private static final List<String> STAMP_WORDS = List.of("печатк", "для документів", "ідентифікаційний код",
        "єдрпоу");
    private static final Pattern SEAL_PLACE = Pattern.compile("(^|\\s)м\\. ?п\\.?($|\\s)");
    private static final String LATIN_LOOK_ALIKES = "abcehikmoptxy";
    private static final String CYRILLIC_LETTERS = "авсенікмортху";
    private static final String UPPER_LOOK_ALIKES = "HB";
    private static final String UPPER_CYRILLIC = "НВ";
    private static final Pattern NOT_LETTER = Pattern.compile("[^\\p{L}]");
    private static final int ASCII_LIMIT = 128;
    private static final int MIN_GUESSED = 5;
    private static final int MAX_EDITS = 2;

    private CertificateKindUtils() {
    }

    /**
     * The kind a line starts with.
     *
     * @param line a recognised line
     * @return the line in sentence case with the kind spelt correctly, empty when it names no kind
     */
    public static Optional<String> kind(String line) {
        String trimmed = TRAILING_MARKS.matcher(line == null ? "" : line).replaceAll("");
        Optional<String> kind = kindAtStart(trimmed);
        if (kind.isEmpty() && STRAY_START.matcher(trimmed).find()) {
            return kindAtStart(STRAY_START.matcher(trimmed).replaceFirst(""));
        }
        return kind;
    }

    private static Optional<String> kindAtStart(String line) {
        String normalised = SimilarityUtils.normalise(line);
        String folded = fold(line);
        for (String kind : KINDS) {
            String text = kind.chars().allMatch(c -> c < ASCII_LIMIT) ? normalised : folded;
            if (text.length() >= kind.length()
                && (text.length() == kind.length() || !Character.isLetter(text.charAt(kind.length())))
                && SimilarityUtils.similarity(text.substring(0, kind.length()), kind)
                    >= IssuerMatcher.MATCH_SIMILARITY) {
                return Optional.of(sentenceCase(kind + text.substring(kind.length())));
            }
        }
        return Optional.empty();
    }

    /**
     * The kind word a misread line stands for: its letters, after the look-alike fold, are at least five and within
     * two edits of a Ukrainian kind word.
     *
     * @param line a recognised line
     * @return the kind word in sentence case, empty when the line is too short or too far from every kind word
     */
    public static Optional<String> guessed(String line) {
        String letters = NOT_LETTER.matcher(fold(line)).replaceAll("");
        if (letters.length() < MIN_GUESSED) {
            return Optional.empty();
        }
        String best = null;
        int bestDistance = MAX_EDITS + 1;
        for (String word : KIND_WORDS) {
            int distance = SimilarityUtils.distance(letters, word);
            if (distance < bestDistance) {
                best = word;
                bestDistance = distance;
            }
        }
        return Optional.ofNullable(best).map(CertificateKindUtils::sentenceCase);
    }

    /**
     * Tells whether a line belongs to a stamp: a stamp word («Печатка», «М.П.», «Для документів», «Ідентифікаційний
     * код», «ЄДРПОУ») or more digits than letters.
     *
     * @param line a recognised line
     * @return true for a stamp line
     */
    public static boolean isStamp(String line) {
        String folded = fold(line);
        long digits = folded.codePoints().filter(Character::isDigit).count();
        long letters = folded.codePoints().filter(Character::isLetter).count();
        return digits > letters || SEAL_PLACE.matcher(folded).find()
            || STAMP_WORDS.stream().anyMatch(folded::contains);
    }

    /**
     * A text with its first letter in upper case and the rest in lower case.
     *
     * @param text the text
     * @return the text in sentence case
     */
    public static String sentenceCase(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.isEmpty() ? lower : lower.substring(0, 1).toUpperCase(Locale.ROOT) + lower.substring(1);
    }

    /**
     * The kind word a class of the kind model stands for: a Ukrainian word printed in Latin letters («Dyplom»)
     * becomes the Ukrainian word, the other classes are their own words.
     *
     * @param kindClass a class of the kind model
     * @return the kind word for the title
     */
    public static String imageKind(String kindClass) {
        return TRANSLITERATED.getOrDefault(kindClass, kindClass);
    }

    /**
     * Whether a line is only a word that stands before a kind word on its own line («Почесна» above «грамота»).
     *
     * @param line the recognised line
     * @return true for «почесна», «похвальна» or «похвальний» alone
     */
    public static boolean isModifier(String line) {
        return MODIFIERS.contains(SimilarityUtils.normalise(NOT_LETTER_OR_SPACE.matcher(line).replaceAll("")));
    }

    /**
     * Whether a line is mostly letters: at least 80 % of its characters other than spaces.
     *
     * @param line the recognised line
     * @return false for a line of misread marks
     */
    public static boolean isMostlyLetters(String line) {
        long marks = line.codePoints().filter(c -> !Character.isWhitespace(c)).count();
        long letters = line.codePoints().filter(Character::isLetter).count();
        return marks > 0 && letters >= MIN_LETTER_SHARE * marks;
    }

    /**
     * Whether an upper-case line may stand for the title when no kind line is found: not an award verb, not the
     * country, mostly letters and with a word of four letters or more.
     *
     * @param line the recognised line
     * @return true when the line may be the title
     */
    public static boolean mayBeTitle(String line) {
        String normalised = SimilarityUtils.normalise(line);
        String letters = SimilarityUtils.normalise(NOT_LETTER_OR_SPACE.matcher(line).replaceAll(""));
        return isMostlyLetters(line)
            && NOT_TITLES.stream().noneMatch(normalised::startsWith)
            && !letters.replace(" ", "").contains(AWARD_VERB)
            && !COUNTRIES.contains(letters)
            && Arrays.stream(letters.split(" ")).anyMatch(word -> word.length() >= MIN_TITLE_WORD);
    }

    private static String fold(String line) {
        String upper = replace(line == null ? "" : line, UPPER_LOOK_ALIKES, UPPER_CYRILLIC);
        return replace(SimilarityUtils.normalise(upper), LATIN_LOOK_ALIKES, CYRILLIC_LETTERS);
    }

    private static String replace(String text, String from, String to) {
        StringBuilder replaced = new StringBuilder(text.length());
        text.chars().forEach(c -> {
            int index = from.indexOf(c);
            replaced.append(index < 0 ? (char) c : to.charAt(index));
        });
        return replaced.toString();
    }
}
