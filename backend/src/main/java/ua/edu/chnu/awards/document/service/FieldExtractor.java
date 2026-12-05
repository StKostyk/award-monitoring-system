package ua.edu.chnu.awards.document.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Suggests the award fields from the recognised lines of a certificate (AC-3.1 to AC-3.4): each field carries the
 * confidence of its lines times the certainty of the rule that found it.
 */
@Component
public class FieldExtractor {

    /** Key of the title. */
    public static final String TITLE = "titleUk";
    /** Key of the description. */
    public static final String DESCRIPTION = "descriptionUk";
    /** Key of the awarding organisation. */
    public static final String ISSUER = "awardingOrganization";
    /** Key of the award date. */
    public static final String DATE = "awardDate";
    /** Longest description suggested. */
    public static final int MAX_DESCRIPTION = 4000;
    /** Longest title suggested (the width of {@code awards.title_uk}). */
    public static final int MAX_TITLE = 500;
    /** Longest issuer suggested (the width of {@code awards.awarding_organization}). */
    public static final int MAX_ISSUER = 255;

    private static final double ANCHORED = Rule.ANCHORED.certainty();
    private static final double POSITIONAL = Rule.POSITIONAL.certainty();
    private static final int SIGNATURE_LINES = 3;
    private static final double GUESSED_CAP = 0.75;
    private static final int TOP_PARTS = 3;
    private static final double ROUNDING = 10_000;
    private static final LocalDate EARLIEST = LocalDate.of(1991, 1, 1);
    private static final ZoneId KYIV = ZoneId.of("Europe/Kyiv");
    private static final Pattern DESCRIPTION_START = Pattern.compile("^(за|for)\\s.*");
    private static final Pattern ORDER = Pattern.compile(".*\\bнаказ.*", Pattern.UNICODE_CHARACTER_CLASS);

    private final IssuerMatcher matcher;
    private final IssuerFinder issuers;
    private final Clock clock;

    /**
     * Builds the extractor.
     *
     * @param matcher the known issuers
     * @param aliases the issuer names learned from corrections
     * @param clock   the clock that bounds the award date
     */
    public FieldExtractor(IssuerMatcher matcher, IssuerAliases aliases, Clock clock) {
        this.matcher = matcher;
        this.issuers = new IssuerFinder(matcher, aliases);
        this.clock = clock;
    }

    /**
     * Extracts the fields from the lines of one document.
     *
     * @param lines the recognised lines in reading order
     * @return the fields found, keyed by {@link #TITLE}, {@link #DESCRIPTION}, {@link #ISSUER} and {@link #DATE}
     */
    public Map<String, Field> extract(List<OcrReading.Line> lines) {
        return extract(lines, null, Optional.empty());
    }

    /**
     * Extracts the fields of one document, using the kind the engine recognised from the image when the text has no
     * kind line (story 3.4.10).
     *
     * @param lines the recognised lines in reading order
     * @param kind  the kind recognised from the image, or null
     * @return the fields found
     */
    public Map<String, Field> extract(List<OcrReading.Line> lines, OcrReading.Kind kind) {
        return extract(lines, kind, Optional.empty());
    }

    /**
     * Extracts the fields of one document of an owner, with the issuer names learned from corrections and the kind
     * recognised from the image.
     *
     * @param lines   the recognised lines in reading order
     * @param kind    the kind recognised from the image, or null
     * @param ownerId the owner of the award
     * @return the fields found
     */
    public Map<String, Field> extract(List<OcrReading.Line> lines, OcrReading.Kind kind, long ownerId) {
        return extract(lines, kind, Optional.of(ownerId));
    }

    /**
     * Extracts the fields from the lines of one document of an owner, with the issuer names learned from
     * corrections (AC-5.3).
     *
     * @param lines   the recognised lines in reading order
     * @param ownerId the owner of the award
     * @return the fields found, keyed by {@link #TITLE}, {@link #DESCRIPTION}, {@link #ISSUER} and {@link #DATE}
     */
    public Map<String, Field> extract(List<OcrReading.Line> lines, long ownerId) {
        return extract(lines, null, Optional.of(ownerId));
    }

    private Map<String, Field> extract(List<OcrReading.Line> lines, OcrReading.Kind kind, Optional<Long> owner) {
        Map<String, Field> fields = new LinkedHashMap<>();
        int kindLine = kindLine(lines);
        Optional<IssuerFinder.Found> issuer = issuers.find(lines, kindLine, owner);
        title(lines, kindLine, kind).ifPresent(field -> fields.put(TITLE, field.cappedAt(MAX_TITLE)));
        description(lines).ifPresent(field -> fields.put(DESCRIPTION, field));
        issuer.map(IssuerFinder.Found::field).ifPresent(field -> fields.put(ISSUER, field.cappedAt(MAX_ISSUER)));
        date(lines).ifPresent(field -> fields.put(DATE, field));
        return fields;
    }

    /**
     * The confidence of a document: the lowest of the title, the issuer and the date, 0 when one is missing.
     *
     * @param fields the extracted fields
     * @return 0 to 1
     */
    public static double score(Map<String, Field> fields) {
        return List.of(TITLE, ISSUER, DATE).stream()
            .mapToDouble(key -> fields.containsKey(key) ? fields.get(key).confidence() : 0)
            .min()
            .orElse(0);
    }

    private static int kindLine(List<OcrReading.Line> lines) {
        for (int i = 0; i < lines.size(); i++) {
            if (CertificateKindUtils.kind(lines.get(i).text()).isPresent()) {
                return i > 0 && CertificateKindUtils.isModifier(lines.get(i - 1).text()) ? i - 1 : i;
            }
        }
        long firstPage = lines.stream().filter(line -> line.page() == 1).count();
        long topThird = (firstPage + TOP_PARTS - 1) / TOP_PARTS;
        for (int i = 0; i < topThird; i++) {
            if (CertificateKindUtils.guessed(lines.get(i).text()).isPresent()) {
                return i;
            }
        }
        return -1;
    }

    private Optional<Field> title(List<OcrReading.Line> lines, int kindLine, OcrReading.Kind image) {
        if (kindLine < 0) {
            return image == null ? positionalTitle(lines) : Optional.of(imageTitle(lines, image));
        }
        OcrReading.Line line = kindPhrase(lines, kindLine);
        Optional<String> exact = CertificateKindUtils.kind(line.text());
        String kind;
        double confidence;
        Rule rule;
        if (exact.isPresent()) {
            if (kindLine + 1 < lines.size() && SimilarityUtils.normalise(line.text()).endsWith(" of")) {
                line = OcrReading.Line.joined(lines.subList(kindLine, kindLine + 2));
            }
            kind = CertificateKindUtils.kind(line.text()).orElseThrow();
            confidence = line.confidence() * ANCHORED;
            rule = Rule.ANCHORED;
        } else {
            kind = CertificateKindUtils.guessed(line.text()).orElseThrow();
            confidence = Math.min(line.confidence() * ANCHORED, GUESSED_CAP);
            rule = Rule.GUESSED;
        }
        return Optional.of(Field.of(kind, confidence, new Evidence(rule, line.confidence(), null)));
    }

    private static Field imageTitle(List<OcrReading.Line> lines, OcrReading.Kind image) {
        String word = CertificateKindUtils.imageKind(image.value());
        String kind = CertificateKindUtils.sentenceCase(word);
        long firstPage = lines.stream().filter(line -> line.page() == 1).count();
        long topThird = (firstPage + TOP_PARTS - 1) / TOP_PARTS;
        for (int i = 0; i < topThird; i++) {
            String line = lines.get(i).text();
            Optional<String> joined = CertificateKindUtils.isModifier(line)
                ? CertificateKindUtils.kind(line.strip() + " " + word).filter(found -> found.contains(" "))
                : Optional.empty();
            if (joined.isPresent()) {
                kind = joined.get();
                break;
            }
        }
        return Field.of(kind, image.probability(), new Evidence(Rule.IMAGE, image.probability(), null));
    }

    private Optional<Field> positionalTitle(List<OcrReading.Line> lines) {
        List<IssuerMatcher.Issuer> known = matcher.issuers();
        return lines.stream()
            .filter(line -> isCapitalised(line.text()) && !CertificateKindUtils.isStamp(line.text())
                && CertificateKindUtils.mayBeTitle(line.text())
                && IssuerMatcher.match(line.text(), known).isEmpty())
            .findFirst()
            .map(line -> Field.of(CertificateKindUtils.sentenceCase(SimilarityUtils.normalise(line.text())),
                line.confidence() * POSITIONAL, new Evidence(Rule.POSITIONAL, line.confidence(), null)));
    }

    private static OcrReading.Line kindPhrase(List<OcrReading.Line> lines, int kindLine) {
        OcrReading.Line line = lines.get(kindLine);
        if (!CertificateKindUtils.isModifier(line.text()) || kindLine + 1 >= lines.size()) {
            return line;
        }
        OcrReading.Line joined = OcrReading.Line.joined(lines.subList(kindLine, kindLine + 2));
        return CertificateKindUtils.kind(joined.text()).isPresent() ? joined : lines.get(kindLine + 1);
    }

    private static Optional<Field> description(List<OcrReading.Line> lines) {
        for (int i = 0; i < lines.size(); i++) {
            if (DESCRIPTION_START.matcher(SimilarityUtils.normalise(lines.get(i).text())).matches()) {
                StringBuilder text = new StringBuilder(lines.get(i).text().strip());
                double sum = lines.get(i).confidence();
                int count = 1;
                for (int j = i + 1; j < lines.size() && isContinuation(lines.get(j).text()); j++) {
                    text.append(' ').append(lines.get(j).text().strip());
                    sum += lines.get(j).confidence();
                    count++;
                }
                String value = text.length() > MAX_DESCRIPTION ? text.substring(0, MAX_DESCRIPTION) : text.toString();
                return Optional.of(Field.of(value, sum / count * ANCHORED,
                    new Evidence(Rule.ANCHORED, sum / count, null)));
            }
        }
        return Optional.empty();
    }

    private Optional<Field> date(List<OcrReading.Line> lines) {
        LocalDate today = LocalDate.now(clock.withZone(KYIV));
        Field best = null;
        double bestCertainty = 0;
        for (int i = 0; i < lines.size(); i++) {
            OcrReading.Line line = lines.get(i);
            Optional<LocalDate> date = CertificateDateUtils.last(line.text(), EARLIEST, today);
            Rule rule = dateRule(line.text(), i, lines.size());
            double certainty = rule.certainty();
            if (date.isPresent() && certainty > bestCertainty) {
                best = Field.of(date.get().toString(), line.confidence() * certainty,
                    new Evidence(rule, line.confidence(), null));
                bestCertainty = certainty;
            }
        }
        return Optional.ofNullable(best);
    }

    private static Rule dateRule(String line, int index, int size) {
        if (ORDER.matcher(SimilarityUtils.normalise(line)).matches()) {
            return Rule.ANCHORED;
        }
        return index >= size - SIGNATURE_LINES ? Rule.POSITIONAL : Rule.FALLBACK;
    }

    private static boolean isContinuation(String line) {
        String text = line.strip();
        return !text.isEmpty() && Character.isLowerCase(text.codePointAt(0))
            && !ORDER.matcher(SimilarityUtils.normalise(text)).matches()
            && CertificateDateUtils.last(text, LocalDate.MIN, LocalDate.MAX).isEmpty();
    }

    private static boolean isCapitalised(String line) {
        long letters = line.codePoints().filter(Character::isLetter).count();
        return letters > 1 && line.codePoints().filter(Character::isLetter).allMatch(Character::isUpperCase);
    }

    /**
     * One suggested value.
     *
     * @param value      the value; a date as ISO {@code yyyy-MM-dd}
     * @param confidence 0 to 1
     * @param recognised the suggestion a learned alias replaced, the key of its votes; null without an alias
     * @param evidence   how the value was found; null for a field not built by the extractor
     */
    public record Field(String value, double confidence, String recognised, Evidence evidence) {

        /**
         * A suggested value without a learned alias or evidence.
         *
         * @param value      the value
         * @param confidence 0 to 1
         */
        public Field(String value, double confidence) {
            this(value, confidence, null, null);
        }

        /**
         * A suggested value with its confidence rounded to four places.
         *
         * @param value      the value
         * @param confidence 0 to 1
         * @param evidence   how the value was found
         * @return the field
         */
        public static Field of(String value, double confidence, Evidence evidence) {
            return new Field(value, Math.round(confidence * ROUNDING) / ROUNDING, null, evidence);
        }

        /**
         * The field with its value cut to a column width.
         *
         * @param length the longest value
         * @return this field, or a copy with the value cut
         */
        public Field cappedAt(int length) {
            return value.length() > length
                ? new Field(value.substring(0, length), confidence, recognised, evidence) : this;
        }
    }

    /**
     * How a value was found; no text of the document.
     *
     * @param rule             the rule that placed the value
     * @param lineConfidence   the mean confidence of the lines it was read from, 0 to 1
     * @param issuerSimilarity for the issuer, the similarity to the nearest known issuer or learned alias, 0 to 1;
     *                         null for the other fields
     */
    public record Evidence(Rule rule, double lineConfidence, Double issuerSimilarity) {
    }

    /**
     * The rule that placed a value.
     */
    public enum Rule {
        /** Next to an anchor: the kind line, an order line or a description start. */
        ANCHORED(1.0),
        /** By its position on the page, without an anchor. */
        POSITIONAL(0.8),
        /** The header kept as read, or a date found anywhere else. */
        FALLBACK(0.6),
        /** A misread kind word taken with a capped confidence. */
        GUESSED(1.0),
        /** The kind word recognised from the image when the text has none (3.4.10). */
        IMAGE(1.0);

        private final double certainty;

        Rule(double certainty) {
            this.certainty = certainty;
        }

        /**
         * The factor the line confidence is multiplied by.
         *
         * @return 0 to 1
         */
        public double certainty() {
            return certainty;
        }
    }

}
