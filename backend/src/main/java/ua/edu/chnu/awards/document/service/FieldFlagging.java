package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.edu.chnu.awards.award.entity.AwardRequest;
import ua.edu.chnu.awards.award.repository.AwardRequestRepository;
import ua.edu.chnu.awards.award.service.AwardOwnership;
import ua.edu.chnu.awards.award.service.ReviewGuards;
import ua.edu.chnu.awards.award.service.ReviewProblemConstants;
import ua.edu.chnu.awards.award.service.ReviewerRule;
import ua.edu.chnu.awards.common.web.ApiProblemException;
import ua.edu.chnu.awards.common.web.FieldViolation;
import ua.edu.chnu.awards.document.dto.FieldFlags;
import ua.edu.chnu.awards.document.dto.FieldFlagsRequest;
import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.repository.DocumentRepository;

import lombok.RequiredArgsConstructor;

/**
 * A reviewer's marks on the fields a certificate read wrong (AC-4.4).
 */
@Service
@RequiredArgsConstructor
public class FieldFlagging {

    private static final String FIELDS = "fields";

    private final DocumentRepository documents;
    private final AwardOwnership ownership;
    private final AwardRequestRepository requests;
    private final ReviewerRule rule;
    private final ReviewGuards guards;
    private final FieldReviewStore reviews;

    /**
     * Replaces the caller's marks on a document of an award whose open request the caller may decide.
     *
     * @param documentId the document
     * @param body       the fields read wrong
     * @return the document's flagged fields
     * @throws DocumentNotFoundException when it does not exist or its award is not readable by the caller
     * @throws AccessDeniedException     when the caller may not review the award
     * @throws ApiProblemException       409 {@code request-closed} when no request is open at the caller's level,
     *                                   409 {@code request-claimed} when a colleague holds the request,
     *                                   422 {@code validation-failed} for a field the document did not read
     */
    @Transactional
    public FieldFlags update(long documentId, FieldFlagsRequest body) {
        Document document = documents.findWithAwardById(documentId)
            .filter(found -> ownership.isReadable(found.getAward()))
            .orElseThrow(() -> new DocumentNotFoundException(documentId));
        AwardRequest request = requests.findByAwardIdForUpdate(document.getAward().getId())
            .filter(found -> !rule.grantsOn(found).isEmpty())
            .orElseThrow(() -> new AccessDeniedException("The caller may not review this award"));
        if (!request.isOpen() || rule.grant(request).isEmpty()) {
            throw new ApiProblemException(HttpStatus.CONFLICT, ReviewProblemConstants.REQUEST_CLOSED,
                "No request of the award is open at your level",
                Map.of("requestStatus", request.getStatus().name()));
        }
        guards.requireNotHeldByOther(request);
        reviews.replaceFlags(documentId, flagged(document, body), ownership.callerId());
        return new FieldFlags(List.copyOf(reviews.flagged(List.of(documentId)).getOrDefault(documentId, Set.of())));
    }

    private static Map<String, BigDecimal> flagged(Document document, FieldFlagsRequest body) {
        if (body == null || body.fields() == null) {
            throw ApiProblemException.validationFailed("The fields are missing",
                List.of(new FieldViolation(FIELDS, "required", "Name the fields read wrong, or none")));
        }
        Map<String, DocumentReadingUtils.ReadField> read = DocumentReadingUtils.fields(document);
        Map<String, BigDecimal> flagged = new LinkedHashMap<>();
        for (String field : body.fields()) {
            DocumentReadingUtils.ReadField reading = FieldReviewStore.MARKABLE.contains(field) ? read.get(field) : null;
            if (reading == null) {
                throw ApiProblemException.validationFailed("The document did not read this field",
                    List.of(new FieldViolation(FIELDS, "not-read", "The document did not read " + field)));
            }
            flagged.put(field, reading.confidence());
        }
        return flagged;
    }
}
