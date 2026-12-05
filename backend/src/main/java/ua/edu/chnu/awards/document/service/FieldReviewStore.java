package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * Reviewer marks on read fields ({@code ocr_field_reviews}): flagged rows from the review pane, unflagged rows
 * from a verified approval (AC-4.4, AC-4.5).
 */
@Component
@RequiredArgsConstructor
public class FieldReviewStore {

    /** The fields a reviewer may mark, as {@code ocr_field_reviews.field} accepts them. */
    public static final Set<String> MARKABLE = Set.of(FieldExtractor.TITLE, FieldExtractor.DESCRIPTION,
        FieldExtractor.ISSUER, FieldExtractor.DATE);

    private static final String DOCUMENT_ID = "documentId";
    private static final String FIELD = "field";
    private static final String FLAGGED_OF = """
        select document_id, field from ocr_field_reviews
         where document_id in (:ids) and flagged
         order by field
        """;
    private static final String DROP = """
        delete from ocr_field_reviews where document_id = :documentId and field = :field and flagged
        """;
    private static final String FLAG = """
        insert into ocr_field_reviews (document_id, field, confidence, flagged, reviewer_id, reviewed_at)
        values (:documentId, :field, :confidence, true, :reviewerId, :now)
        on conflict (document_id, field) do update
           set confidence = excluded.confidence, flagged = true, reviewer_id = excluded.reviewer_id,
               reviewed_at = excluded.reviewed_at
        """;
    private static final String CONFIRM = """
        insert into ocr_field_reviews (document_id, field, confidence, flagged, reviewer_id, reviewed_at)
        values (:documentId, :field, :confidence, false, :reviewerId, :now)
        on conflict (document_id, field) do nothing
        """;

    private static final String CLEAR = "delete from ocr_field_reviews where document_id = :documentId";

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    /**
     * The flagged fields of several documents.
     *
     * @param documentIds the documents
     * @return document to its flagged field keys; documents without a flag are absent
     */
    public Map<Long, Set<String>> flagged(Collection<Long> documentIds) {
        Map<Long, Set<String>> flagged = new HashMap<>();
        if (documentIds.isEmpty()) {
            return flagged;
        }
        jdbc.query(FLAGGED_OF, Map.of("ids", documentIds), row -> {
            flagged.computeIfAbsent(row.getLong("document_id"), id -> new LinkedHashSet<>())
                .add(row.getString("field"));
        });
        return flagged;
    }

    /**
     * Replaces the flagged fields of a document: named fields become flagged with the confidence shown, flags of
     * fields no longer named are removed; unflagged rows of a verified approval stay.
     *
     * @param documentId the document
     * @param fields     field key to the confidence of its reading
     * @param reviewerId the reviewer
     */
    public void replaceFlags(long documentId, Map<String, BigDecimal> fields, long reviewerId) {
        Set<String> before = flagged(List.of(documentId)).getOrDefault(documentId, Set.of());
        Set<String> dropped = new HashSet<>(before);
        dropped.removeAll(fields.keySet());
        dropped.forEach(field -> jdbc.update(DROP, Map.of(DOCUMENT_ID, documentId, FIELD, field)));
        Timestamp now = Timestamp.from(clock.instant());
        fields.forEach((field, confidence) -> jdbc.update(FLAG, new MapSqlParameterSource()
            .addValue(DOCUMENT_ID, documentId).addValue(FIELD, field).addValue("confidence", confidence)
            .addValue("reviewerId", reviewerId).addValue("now", now)));
    }

    /**
     * Removes every mark of a document, so marks never apply to a newer reading.
     *
     * @param documentId the document being read again
     */
    public void clear(long documentId) {
        jdbc.update(CLEAR, Map.of(DOCUMENT_ID, documentId));
    }

    /**
     * Adds an unflagged row for every named field of a document that has no row yet.
     *
     * @param documentId the document
     * @param fields     field key to the confidence of its reading, as the review pane showed it
     * @param reviewerId the reviewer who approved
     */
    public void confirm(long documentId, Map<String, BigDecimal> fields, long reviewerId) {
        Timestamp now = Timestamp.from(clock.instant());
        fields.entrySet().stream().filter(entry -> MARKABLE.contains(entry.getKey())).forEach(entry ->
            jdbc.update(CONFIRM, new MapSqlParameterSource()
                .addValue(DOCUMENT_ID, documentId).addValue(FIELD, entry.getKey())
                .addValue("confidence", entry.getValue()).addValue("reviewerId", reviewerId).addValue("now", now)));
    }
}
