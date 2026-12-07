package ua.edu.chnu.awards.document.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentProcessingStatus;
import ua.edu.chnu.awards.document.service.DocumentReadingUtils;
import ua.edu.chnu.awards.document.service.FieldModel;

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
     * @param model       the field model; a field gets its calibrated probability while it is on
     * @param reviewBelow the threshold in force: a field whose probability (confidence while the model is off) is
     *                    below it needs the owner's review; every field does when no threshold was found
     * @return the response
     */
    public static DocumentExtractionResponse of(Document document, FieldModel model, ThresholdInForce reviewBelow) {
        Map<String, Object> metadata = document.getParsedMetadata();
        boolean read = !document.getProcessingStatus().isDue() && document.getProcessedAt() != null;
        Object source = metadata.get("source");
        Map<String, DocumentReadingUtils.ReadField> fields = read ? DocumentReadingUtils.fields(document) : Map.of();
        return new DocumentExtractionResponse(document.getId(), document.getProcessingStatus(),
            document.getProcessedAt(), read ? document.getConfidenceScore() : null,
            read && source != null ? source.toString() : null,
            new Fields(field(fields, "titleUk", model, reviewBelow), field(fields, "descriptionUk", model, reviewBelow),
                field(fields, "awardingOrganization", model, reviewBelow),
                field(fields, "awardDate", model, reviewBelow)));
    }

    private static Field field(Map<String, DocumentReadingUtils.ReadField> fields, String name, FieldModel model,
                               ThresholdInForce reviewBelow) {
        DocumentReadingUtils.ReadField read = fields.get(name);
        if (read == null) {
            return null;
        }
        BigDecimal probability = model.probability(name, read.confidence(), read.features());
        BigDecimal shown = probability == null ? read.confidence() : probability;
        return new Field(read.value(), read.confidence(), probability, !reviewBelow.passes(shown));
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
     * @param confidence  the confidence of the reading, 0 to 1
     * @param probability the calibrated probability that the value is right, 0 to 1; null while the model is off
     * @param needsReview true when the probability (confidence while the model is off) is below the threshold in
     *                    force
     */
    public record Field(String value, BigDecimal confidence, BigDecimal probability, boolean needsReview) {
    }
}
