package ua.edu.chnu.awards.document.service;

import java.util.List;
import java.util.Optional;

/**
 * Finds the awarding organisation above the kind line of a certificate (AC-3.3): a known issuer read with errors,
 * the issuing unit above a known parent read in the genitive, the header kept as read when none matches and it is
 * mostly letters, and the name an owner's corrections taught (AC-5.3).
 */
final class IssuerFinder {

    private static final int HEADER_LINES = 3;
    private static final List<String> UNIT_WORDS = List.of("управління", "комітет", "департамент", "відділ",
        "служба", "факультет", "кафедра", "центр");
    private static final double UNIT_SIMILARITY = 0.8;

    private final IssuerMatcher matcher;
    private final IssuerAliases aliases;

    /**
     * Builds the finder.
     *
     * @param matcher the known issuers
     * @param aliases the issuer names learned from corrections
     */
    IssuerFinder(IssuerMatcher matcher, IssuerAliases aliases) {
        this.matcher = matcher;
        this.aliases = aliases;
    }

    /**
     * Finds the issuer of one document.
     *
     * @param lines    the recognised lines in reading order
     * @param kindLine the index of the kind line, -1 without one
     * @param owner    the owner of the award, empty when the learned names do not apply
     * @return the issuer, empty when the kind line is the first line or no known issuer heads a page without one
     */
    Optional<Found> find(List<OcrReading.Line> lines, int kindLine, Optional<Long> owner) {
        return issuer(lines, kindLine).map(found -> owner.map(ownerId -> learned(found, ownerId)).orElse(found));
    }

    private Optional<Found> issuer(List<OcrReading.Line> lines, int kindLine) {
        if (kindLine == 0) {
            return Optional.empty();
        }
        List<IssuerMatcher.Issuer> issuers = matcher.issuers();
        if (kindLine < 0) {
            return known(lines, 0, Math.min(HEADER_LINES, lines.size()), issuers, FieldExtractor.Rule.POSITIONAL);
        }
        int first = Math.max(0, kindLine - HEADER_LINES);
        Optional<Found> known = known(lines, first, kindLine, issuers, FieldExtractor.Rule.ANCHORED);
        if (known.isPresent()) {
            return known;
        }
        OcrReading.Line header = OcrReading.Line.joined(lines.subList(first, kindLine));
        if (!CertificateKindUtils.isMostlyLetters(header.text())) {
            return Optional.empty();
        }
        FieldExtractor.Evidence evidence = new FieldExtractor.Evidence(FieldExtractor.Rule.FALLBACK,
            header.confidence(), IssuerMatcher.nearest(header.text(), issuers));
        return Optional.of(new Found(FieldExtractor.Field.of(header.text(),
            header.confidence() * FieldExtractor.Rule.FALLBACK.certainty(), evidence), null, header.confidence()));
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
        FieldExtractor.Field field = FieldExtractor.Field.of(value,
            found.lineConfidence() * FieldExtractor.Rule.ANCHORED.certainty(),
            new FieldExtractor.Evidence(found.field().evidence().rule(), found.lineConfidence(), 1.0));
        return new Found(new FieldExtractor.Field(field.value(), field.confidence(), found.field().value(),
            field.evidence()), known, found.lineConfidence());
    }

    private static Optional<Found> known(List<OcrReading.Line> lines, int first, int last,
                                         List<IssuerMatcher.Issuer> issuers, FieldExtractor.Rule rule) {
        Found best = null;
        double bestSimilarity = 0;
        int bestStart = first;
        String bestText = "";
        for (int start = first; start < last; start++) {
            for (int end = start + 1; end <= last; end++) {
                OcrReading.Line window = OcrReading.Line.joined(lines.subList(start, end));
                Optional<IssuerMatcher.Match> match = IssuerMatcher.match(window.text(), issuers);
                if (match.isPresent() && match.get().similarity() > bestSimilarity) {
                    IssuerMatcher.Issuer issuer = match.get().issuer();
                    FieldExtractor.Evidence evidence = new FieldExtractor.Evidence(rule, window.confidence(),
                        match.get().similarity());
                    best = new Found(FieldExtractor.Field.of(issuer.nominative(),
                        window.confidence() * rule.certainty(), evidence), issuer, window.confidence());
                    bestSimilarity = match.get().similarity();
                    bestStart = start;
                    bestText = window.text();
                }
            }
        }
        if (best == null) {
            return Optional.empty();
        }
        return Optional.of(withUnit(best, bestText, lines.subList(first, bestStart), rule));
    }

    private static Found withUnit(Found parent, String read, List<OcrReading.Line> above, FieldExtractor.Rule rule) {
        IssuerMatcher.Issuer issuer = parent.known();
        int unit = above.size() - 1;
        while (unit >= 0 && !isUnit(above.get(unit).text())) {
            unit--;
        }
        if (unit < 0 || issuer.genitive() == null || SimilarityUtils.similarity(read, issuer.genitive())
            <= SimilarityUtils.similarity(read, issuer.nominative())) {
            return parent;
        }
        OcrReading.Line name = OcrReading.Line.joined(above.subList(unit, above.size()));
        String text = name.text().codePoints().filter(Character::isLetter).allMatch(Character::isUpperCase)
            ? CertificateKindUtils.sentenceCase(name.text()) : name.text();
        double confidence = Math.min(name.confidence(), parent.lineConfidence());
        FieldExtractor.Evidence evidence = new FieldExtractor.Evidence(rule, confidence,
            parent.field().evidence().issuerSimilarity());
        return new Found(FieldExtractor.Field.of(text + " " + issuer.genitive(), confidence * rule.certainty(),
            evidence), null, confidence);
    }

    private static boolean isUnit(String line) {
        String[] words = SimilarityUtils.normalise(line).split(" ", 2);
        return UNIT_WORDS.stream().anyMatch(word -> SimilarityUtils.similarity(words[0], word) >= UNIT_SIMILARITY);
    }

    /**
     * An issuer found.
     *
     * @param field          the suggested value
     * @param known          the known issuer it names, null for a header kept as read or an owner's own name
     * @param lineConfidence the mean confidence of the lines it was read from
     */
    record Found(FieldExtractor.Field field, IssuerMatcher.Issuer known, double lineConfidence) {
    }
}
