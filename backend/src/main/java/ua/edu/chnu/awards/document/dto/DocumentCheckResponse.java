package ua.edu.chnu.awards.document.dto;

import java.math.BigDecimal;
import java.util.List;

import ua.edu.chnu.awards.award.entity.DocumentCheckStatus;
import ua.edu.chnu.awards.document.service.DocumentCheck.FieldResult;

/**
 * How an award compares with what its certificates and diplomas read (AC-4.1); never the recognised text.
 *
 * @param awardId        the award
 * @param check          the award's check; null for a draft or without a certificate
 * @param confidence     the lowest probability (confidence while the model is off) among the compared fields; null
 *                       without a reading
 * @param recipientNamed whether a read document names the recipient; null without a recognised text
 * @param fields         the compared fields; empty for a draft, without a certificate or while it is read
 */
public record DocumentCheckResponse(long awardId, DocumentCheckStatus check, BigDecimal confidence,
                                    Boolean recipientNamed, List<Field> fields) {

    /**
     * Keeps a copy of the fields.
     */
    public DocumentCheckResponse {
        fields = List.copyOf(fields);
    }

    /**
     * One compared field.
     *
     * @param field      the field key
     * @param awardValue the submitted value
     * @param readValue  the value of the reading the result rests on; null when not found
     * @param confidence  the confidence of that reading; null when not found
     * @param probability the calibrated probability that it is right; null when not found or the model is off
     * @param threshold   the value a match needs
     * @param result      the result
     * @param documentId  the document of that reading; null when not found
     * @param flagged     whether a reviewer marked that reading wrong
     */
    public record Field(String field, String awardValue, String readValue, BigDecimal confidence,
                        BigDecimal probability, BigDecimal threshold, FieldResult result, Long documentId,
                        boolean flagged) {
    }
}
