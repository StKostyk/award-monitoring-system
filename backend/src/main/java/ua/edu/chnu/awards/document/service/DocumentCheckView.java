package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.award.service.AwardOwnership;
import ua.edu.chnu.awards.document.dto.DocumentCheckResponse;
import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentType;
import ua.edu.chnu.awards.document.repository.DocumentRepository;

import lombok.RequiredArgsConstructor;

/**
 * The document check of one award as the review pane shows it (AC-4.1, AC-4.2).
 */
@Service
@RequiredArgsConstructor
public class DocumentCheckView {

    private static final Set<DocumentType> CERTIFICATES = EnumSet.of(DocumentType.CERTIFICATE, DocumentType.DIPLOMA);

    private final AwardOwnership ownership;
    private final DocumentCheck check;
    private final DocumentRepository documents;
    private final FieldReviewStore reviews;
    private final RiskThresholds thresholds;

    /**
     * The check of an award the caller may read.
     *
     * @param awardId the award
     * @return the check; a draft answers no check and no fields
     */
    @Transactional(readOnly = true)
    public DocumentCheckResponse of(long awardId) {
        Award award = ownership.readableWithDetails(awardId);
        if (award.isDraft()) {
            return new DocumentCheckResponse(awardId, null, null, null, List.of());
        }
        DocumentCheck.Result result = check.evaluate(award);
        List<Document> certificates = documents.findByAwardIdOrderByUploadedAtAscIdAsc(awardId).stream()
            .filter(document -> CERTIFICATES.contains(document.getType()))
            .toList();
        Map<Long, Set<String>> flagged = reviews.flagged(certificates.stream().map(Document::getId).toList());
        Map<String, String> submitted = DocumentCheck.submitted(award);
        BigDecimal threshold = thresholds.inForce().value();
        List<DocumentCheckResponse.Field> fields = new ArrayList<>();
        for (String field : DocumentCheck.FIELDS) {
            DocumentCheck.FieldCheck checked = result.fields().get(field);
            if (checked != null) {
                fields.add(new DocumentCheckResponse.Field(field, submitted.get(field), checked.readValue(),
                    checked.confidence(), checked.probability(), threshold, checked.result(),
                    checked.documentId(),
                    checked.documentId() != null
                        && flagged.getOrDefault(checked.documentId(), Set.of()).contains(field)));
            }
        }
        Boolean named = award.isUnitAward() ? null
            : RecipientNameUtils.named(award.getOwner().getLastName(),
                certificates.stream().map(DocumentReadingUtils::text).filter(Objects::nonNull).toList())
                .orElse(null);
        return new DocumentCheckResponse(awardId, result.status(), result.confidence(), named, fields);
    }
}
