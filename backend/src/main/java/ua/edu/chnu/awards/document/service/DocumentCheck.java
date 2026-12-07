package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.award.entity.AwardStatus;
import ua.edu.chnu.awards.award.entity.DocumentCheckStatus;
import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentType;
import ua.edu.chnu.awards.document.repository.DocumentRepository;

import lombok.RequiredArgsConstructor;

/**
 * Compares the submitted title, awarding organisation and date of an award with what its certificates and diplomas
 * read (AC-3.1) and stores the result on the award (AC-3.2), without changing the award's version.
 */
@Component
@RequiredArgsConstructor
public class DocumentCheck {

    /** The fields compared, in the order of the check. */
    public static final List<String> FIELDS = List.of(FieldExtractor.TITLE, FieldExtractor.ISSUER,
        FieldExtractor.DATE);

    private static final Set<DocumentType> CERTIFICATES = EnumSet.of(DocumentType.CERTIFICATE, DocumentType.DIPLOMA);
    private static final String STORE = """
        update awards set document_check = :check, document_confidence = :confidence, document_check_model = :model
         where award_id = :awardId
           and (document_check is distinct from :check or document_confidence is distinct from :confidence
                or document_check_model is distinct from :model)
        """;

    private final DocumentRepository documents;
    private final IssuerAliases aliases;
    private final IssuerMatcher matcher;
    private final RiskThresholds thresholds;
    private final NamedParameterJdbcTemplate jdbc;
    private final FieldModel model;

    /**
     * Computes and stores the check of a submitted award waiting for a decision (AC-3.3) with the version of the
     * field model it used (AC-4.3); a draft or a decided award keeps what it had.
     *
     * @param award the award
     */
    public void refresh(Award award) {
        if (award.getStatus() != AwardStatus.PENDING) {
            return;
        }
        Result result = evaluate(award);
        jdbc.update(STORE, new MapSqlParameterSource()
            .addValue("awardId", award.getId())
            .addValue("check", result.status() == null ? null : result.status().name())
            .addValue("confidence", result.confidence())
            .addValue("model", model.version()));
    }

    /**
     * Computes the check of an award from its certificates and diplomas in their current state.
     *
     * @param award the award
     * @return the check; status and confidence null without a certificate or diploma
     */
    public Result evaluate(Award award) {
        List<Document> certificates = documents.findByAwardIdOrderByUploadedAtAscIdAsc(award.getId()).stream()
            .filter(document -> CERTIFICATES.contains(document.getType()))
            .toList();
        if (certificates.isEmpty()) {
            return new Result(null, null, Map.of());
        }
        if (certificates.stream().anyMatch(document -> document.getProcessingStatus().isDue())) {
            return new Result(DocumentCheckStatus.PENDING, null, Map.of());
        }
        Map<String, String> submitted = submitted(award);
        BigDecimal atLeast = thresholds.inForce().atLeast();
        Map<String, FieldCheck> fields = new LinkedHashMap<>();
        for (String field : FIELDS) {
            fields.put(field, field(field, submitted.get(field), readings(certificates, field, model), award,
                atLeast));
        }
        boolean matches = fields.values().stream().allMatch(check -> check.result() == FieldResult.MATCH);
        BigDecimal confidence = fields.values().stream().map(FieldCheck::shown).filter(Objects::nonNull)
            .min(Comparator.naturalOrder()).orElse(null);
        return new Result(matches ? DocumentCheckStatus.MATCHES : DocumentCheckStatus.CHECK, confidence, fields);
    }

    private FieldCheck field(String field, String submitted, List<Reading> readings, Award award,
                             BigDecimal atLeast) {
        if (readings.isEmpty()) {
            return new FieldCheck(FieldResult.NOT_FOUND, null, null, null, null);
        }
        Reading reading = readings.stream()
            .filter(candidate -> equal(field, candidate, submitted, award))
            .max(Comparator.comparing(Reading::shown))
            .orElse(null);
        if (reading == null) {
            Reading best = readings.stream().max(Comparator.comparing(Reading::shown)).orElseThrow();
            return best.check(FieldResult.DIFFERS);
        }
        boolean reached = atLeast != null && reading.shown().compareTo(atLeast) >= 0;
        return reading.check(reached ? FieldResult.MATCH : FieldResult.LOW);
    }

    private boolean equal(String field, Reading reading, String submitted, Award award) {
        if (SimilarityUtils.same(reading.value(), submitted)) {
            return true;
        }
        if (!FieldExtractor.ISSUER.equals(field)) {
            return false;
        }
        String recognised = reading.recognised() == null ? reading.value() : reading.recognised();
        return SimilarityUtils.same(recognised, submitted)
            || aliases.lookup(award.getOwner().getId(), SimilarityUtils.normalise(recognised))
                .filter(alias -> SimilarityUtils.same(alias.value(), submitted))
                .filter(alias -> matcher.standsFor(alias, recognised))
                .isPresent();
    }

    private static List<Reading> readings(List<Document> certificates, String field, FieldModel model) {
        List<Reading> readings = new ArrayList<>();
        for (Document document : certificates) {
            DocumentReadingUtils.ReadField read = DocumentReadingUtils.fields(document).get(field);
            if (read != null) {
                readings.add(new Reading(read.value(), read.confidence(),
                    model.probability(field, read.confidence(), read.features()), read.recognised(),
                    document.getId()));
            }
        }
        return readings;
    }

    /**
     * The values the owner submitted for the compared fields.
     *
     * @param award the award
     * @return field key to the submitted value; a value may be null
     */
    public static Map<String, String> submitted(Award award) {
        Map<String, String> submitted = new HashMap<>();
        submitted.put(FieldExtractor.TITLE, award.getTitleUk());
        submitted.put(FieldExtractor.ISSUER, award.getAwardingOrganization());
        submitted.put(FieldExtractor.DATE, Objects.toString(award.getAwardDate(), null));
        return submitted;
    }

    /**
     * The result of one field.
     */
    public enum FieldResult {
        /** Equal and read at or above the threshold. */
        MATCH,
        /** Equal but read below the threshold. */
        LOW,
        /** Read with another value. */
        DIFFERS,
        /** No document read the field. */
        NOT_FOUND
    }

    /**
     * The check of one field.
     *
     * @param result      the result
     * @param confidence  the confidence of the reading it rests on; null when not found
     * @param probability the calibrated probability that this reading is right; null when not found or the field
     *                    model is off
     * @param readValue   the value of that reading; null when not found
     * @param documentId  the document of that reading; null when not found
     */
    public record FieldCheck(FieldResult result, BigDecimal confidence, BigDecimal probability, String readValue,
                             Long documentId) {

        /**
         * The value compared with the threshold and shown in the pane (AC-4.2, AC-4.5).
         *
         * @return the probability while the field model is on, the confidence otherwise; null when not found
         */
        public BigDecimal shown() {
            return probability == null ? confidence : probability;
        }
    }

    /**
     * The check of an award.
     *
     * @param status     the result; null without a certificate or diploma
     * @param confidence the lowest probability (the lowest confidence while the field model is off) among the
     *                   compared fields; null without a reading
     * @param fields     the field checks by field key; empty while pending or without a certificate
     */
    public record Result(DocumentCheckStatus status, BigDecimal confidence, Map<String, FieldCheck> fields) {

        /**
         * Keeps a copy of the field checks.
         */
        public Result {
            fields = Map.copyOf(fields);
        }
    }

    private record Reading(String value, BigDecimal confidence, BigDecimal probability, String recognised,
                           Long documentId) {

        BigDecimal shown() {
            return probability == null ? confidence : probability;
        }

        FieldCheck check(FieldResult result) {
            return new FieldCheck(result, confidence, probability, value, documentId);
        }
    }
}
