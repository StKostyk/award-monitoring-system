package ua.edu.chnu.awards.document.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * Suggests the award fields from the recognised lines of a certificate (AC-3.1 to AC-3.4): each field carries the
 * confidence of its lines times the certainty of the rule that found it.
 */
@Component
@RequiredArgsConstructor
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

    private static final double ANCHORED = 1.0;
    private static final double POSITIONAL = 0.8;
    private static final double FALLBACK = 0.6;
    private static final int SIGNATURE_LINES = 3;
    private static final int HEADER_LINES = 3;
    private static final double GUESSED_CAP = 0.75;
    private static final int TOP_PARTS = 3;
    private static final double ROUNDING = 10_000;
    private static final LocalDate EARLIEST = LocalDate.of(1991, 1, 1);
    private static final ZoneId KYIV = ZoneId.of("Europe/Kyiv");
    private static final Pattern DESCRIPTION_START = Pattern.compile("^(за|for)\\s.*");
    private static final Pattern ORDER = Pattern.compile(".*\\bнаказ.*", Pattern.UNICODE_CHARACTER_CLASS);

    private final IssuerMatcher matcher;
    private final IssuerAliases aliases;
    private final Clock clock;

    /**
     * Extracts the fields from the lines of one document.
     *
     * @param lines the recognised lines in reading order
     * @return the fields found, keyed by {@link #TITLE}, {@link #DESCRIPTION}, {@link #ISSUER} and {@link #DATE}
     */
    public Map<String, Field> extract(List<OcrReading.Line> lines) {
        return extract(lines, Optional.empty());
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
        return extract(lines, Optional.of(ownerId));
    }

    private Map<String, Field> extract(List<OcrReading.Line> lines, Optional<Long> owner) {
        Map<String, Field> fields = new LinkedHashMap<>();
        int kindLine = kindLine(lines);
        Optional<Found> issuer = issuer(lines, kindLine)
            .map(found -> owner.map(ownerId -> learned(found, ownerId)).orElse(found));
        title(lines, kindLine, issuer).ifPresent(field -> fields.put(TITLE, field.cappedAt(MAX_TITLE)));
        description(lines).ifPresent(field -> fields.put(DESCRIPTION, field));
        issuer.map(Found::field).ifPresent(field -> fields.put(ISSUER, field.cappedAt(MAX_ISSUER)));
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
        return Stream.of(TITLE, ISSUER, DATE)
            .mapToDouble(key -> fields.containsKey(key) ? fields.get(key).confidence() : 0)
            .min()
            .orElse(0);
    }

    private static int kindLine(List<OcrReading.Line> lines) {
        for (int i = 0; i < lines.size(); i++) {
            if (CertificateKindUtils.kind(lines.get(i).text()).isPresent()) {
                return i;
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

    private Optional<Found> issuer(List<OcrReading.Line> lines, int kindLine) {
        if (kindLine == 0) {
            return Optional.empty();
        }
        List<IssuerMatcher.Issuer> issuers = matcher.issuers();
        if (kindLine < 0) {
            return known(lines, 0, Math.min(HEADER_LINES, lines.size()), issuers, POSITIONAL);
        }
        int first = Math.max(0, kindLine - HEADER_LINES);
        Optional<Found> known = known(lines, first, kindLine, issuers, ANCHORED);
        if (known.isPresent()) {
            return known;
        }
        OcrReading.Line header = joined(lines.subList(first, kindLine));
        return Optional.of(new Found(field(header.text(), header.confidence() * FALLBACK), null, header.confidence()));
    }

    private Found learned(Found found, long ownerId) {
        Optional<IssuerAliases.Alias> alias = aliases.lookup(ownerId, SimilarityUtils.normalise(found.field().value()));
        if (alias.isEmpty()) {
            return found;
        }
        IssuerMatcher.Issuer known = IssuerMatcher.match(alias.get().value(), matcher.issuers())
            .map(IssuerMatcher.Match::issuer).orElse(null);
        if (!alias.get().own() && known == null) {
            return found;
        }
        String value = alias.get().own() ? alias.get().value() : known.nominative();
        Field field = field(value, found.lineConfidence() * ANCHORED);
        return new Found(new Field(field.value(), field.confidence(), found.field().value()), known,
            found.lineConfidence());
    }

    private static Optional<Found> known(List<OcrReading.Line> lines, int first, int last,
                                         List<IssuerMatcher.Issuer> issuers, double certainty) {
        Found best = null;
        double bestSimilarity = 0;
        for (int start = first; start < last; start++) {
            for (int end = start + 1; end <= last; end++) {
                OcrReading.Line window = joined(lines.subList(start, end));
                Optional<IssuerMatcher.Match> match = IssuerMatcher.match(window.text(), issuers);
                if (match.isPresent() && match.get().similarity() > bestSimilarity) {
                    IssuerMatcher.Issuer issuer = match.get().issuer();
                    best = new Found(field(issuer.nominative(), window.confidence() * certainty), issuer,
                        window.confidence());
                    bestSimilarity = match.get().similarity();
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static OcrReading.Line joined(List<OcrReading.Line> lines) {
        String text = lines.stream().map(line -> line.text().strip()).collect(Collectors.joining(" "));
        double confidence = lines.stream().mapToDouble(OcrReading.Line::confidence).average().orElse(0);
        return new OcrReading.Line(text, confidence);
    }

    private static Optional<Field> title(List<OcrReading.Line> lines, int kindLine, Optional<Found> issuer) {
        if (kindLine < 0) {
            return lines.stream()
                .filter(line -> isCapitalised(line.text()) && !CertificateKindUtils.isStamp(line.text()))
                .findFirst()
                .map(line -> field(CertificateKindUtils.sentenceCase(SimilarityUtils.normalise(line.text())),
                    line.confidence() * POSITIONAL));
        }
        OcrReading.Line line = lines.get(kindLine);
        Optional<String> exact = CertificateKindUtils.kind(line.text());
        String kind;
        double confidence;
        if (exact.isPresent()) {
            if (kindLine + 1 < lines.size() && SimilarityUtils.normalise(line.text()).endsWith(" of")) {
                line = joined(lines.subList(kindLine, kindLine + 2));
            }
            kind = CertificateKindUtils.kind(line.text()).orElseThrow();
            confidence = line.confidence() * ANCHORED;
        } else {
            kind = CertificateKindUtils.guessed(line.text()).orElseThrow();
            confidence = Math.min(line.confidence() * ANCHORED, GUESSED_CAP);
        }
        Optional<Found> named = issuer.filter(found -> found.known() != null && found.known().genitive() != null);
        if (named.isEmpty()) {
            return Optional.of(field(kind, confidence));
        }
        return Optional.of(field(kind + " " + named.get().known().genitive(),
            Math.min(confidence, named.get().field().confidence())));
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
                return Optional.of(field(value, sum / count * ANCHORED));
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
            double certainty = certainty(line.text(), i, lines.size());
            if (date.isPresent() && certainty > bestCertainty) {
                best = field(date.get().toString(), line.confidence() * certainty);
                bestCertainty = certainty;
            }
        }
        return Optional.ofNullable(best);
    }

    private static double certainty(String line, int index, int size) {
        if (ORDER.matcher(SimilarityUtils.normalise(line)).matches()) {
            return ANCHORED;
        }
        return index >= size - SIGNATURE_LINES ? POSITIONAL : FALLBACK;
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

    private static Field field(String value, double confidence) {
        return new Field(value, Math.round(confidence * ROUNDING) / ROUNDING);
    }

    /**
     * One suggested value.
     *
     * @param value      the value; a date as ISO {@code yyyy-MM-dd}
     * @param confidence 0 to 1
     * @param recognised the suggestion a learned alias replaced, the key of its votes; null without an alias
     */
    public record Field(String value, double confidence, String recognised) {

        /**
         * A suggested value without a learned alias.
         *
         * @param value      the value
         * @param confidence 0 to 1
         */
        public Field(String value, double confidence) {
            this(value, confidence, null);
        }

        /**
         * The field with its value cut to a column width.
         *
         * @param length the longest value
         * @return this field, or a copy with the value cut
         */
        public Field cappedAt(int length) {
            return value.length() > length ? new Field(value.substring(0, length), confidence, recognised) : this;
        }
    }

    private record Found(Field field, IssuerMatcher.Issuer known, double lineConfidence) {
    }
}
