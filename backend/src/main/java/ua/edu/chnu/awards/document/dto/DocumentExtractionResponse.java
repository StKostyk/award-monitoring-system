package ua.edu.chnu.awards.document.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentProcessingStatus;

/**
 * What the reading of a document suggests for the award form. The recognised text itself is never part of it.
 *
 * @param documentId  the document
 * @param status      where the reading stands
 * @param processedAt when the reading finished, null before
 * @param confidence  the confidence of the reading, null before it finished
 * @param source      {@code OCR} or {@code TEXT_LAYER}, null before it finished
 * @param fields      the suggested values; empty until fields are extracted
 */
public record DocumentExtractionResponse(long documentId, DocumentProcessingStatus status, Instant processedAt,
                                         BigDecimal confidence, String source, Fields fields) {

    /**
     * The extraction of a document.
     *
     * @param document    the document
     * @param reviewBelow the confidence below which a field needs the owner's review
     * @return the response
     */
    public static DocumentExtractionResponse of(Document document, BigDecimal reviewBelow) {
        Map<String, Object> metadata = document.getParsedMetadata();
        boolean read = !document.getProcessingStatus().isDue() && document.getProcessedAt() != null;
        Object source = metadata.get("source");
        Map<?, ?> fields = read && metadata.get("fields") instanceof Map<?, ?> map ? map : Map.of();
        return new DocumentExtractionResponse(document.getId(), document.getProcessingStatus(),
            document.getProcessedAt(), read ? document.getConfidenceScore() : null,
            read && source != null ? source.toString() : null,
            new Fields(field(fields, "titleUk", reviewBelow),
                field(fields, "descriptionUk", reviewBelow),
                field(fields, "awardingOrganization", reviewBelow), field(fields, "awardDate", reviewBelow)));
    }

    private static Field field(Map<?, ?> fields, String name, BigDecimal reviewBelow) {
        if (!(fields.get(name) instanceof Map<?, ?> field) || field.get("value") == null) {
            return null;
        }
        BigDecimal confidence = field.get("confidence") instanceof Number number
            ? new BigDecimal(number.toString()) : BigDecimal.ZERO;
        return new Field(field.get("value").toString(), confidence, confidence.compareTo(reviewBelow) < 0);
    }

    /**
     * The suggested fields; each is absent when it was not found.
     *
     * @param titleUk              the award title
     * @param descriptionUk        the description
     * @param awardingOrganization the issuer
     * @param awardDate            the award date, an ISO date
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Fields(Field titleUk, Field descriptionUk, Field awardingOrganization, Field awardDate) {
    }

    /**
     * One suggested value.
     *
     * @param value       the value
     * @param confidence  0 to 1
     * @param needsReview true below the review threshold
     */
    public record Field(String value, BigDecimal confidence, boolean needsReview) {
    }
}
