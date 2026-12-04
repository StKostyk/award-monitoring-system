package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.entity.DocumentType;
import ua.edu.chnu.awards.document.repository.DocumentRepository;

import lombok.RequiredArgsConstructor;

/**
 * A verified approval: the read certificates and diplomas of the award become verified and every field the review
 * pane showed without a reviewer mark is recorded as read right (AC-4.5); fields the pane did not show stay
 * unlabelled.
 */
@Component
@RequiredArgsConstructor
public class DocumentVerification {

    private static final Set<DocumentType> CERTIFICATES = EnumSet.of(DocumentType.CERTIFICATE, DocumentType.DIPLOMA);

    private final DocumentRepository documents;
    private final DocumentCheck check;
    private final FieldReviewStore reviews;

    /**
     * Verifies the documents of an approved award inside the decision's transaction.
     *
     * @param awardId    the award
     * @param reviewerId the reviewer who approved
     * @return the number of documents that became verified
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int verify(long awardId, long reviewerId) {
        List<Document> read = documents.findByAwardIdOrderByUploadedAtAscIdAsc(awardId).stream()
            .filter(document -> CERTIFICATES.contains(document.getType()))
            .toList();
        if (read.isEmpty()) {
            return 0;
        }
        Map<String, DocumentCheck.FieldCheck> shown = check.evaluate(read.getFirst().getAward()).fields();
        Set<Long> verified = new HashSet<>();
        read.stream().filter(Document::verify).map(Document::getId).forEach(verified::add);
        Map<Long, Map<String, BigDecimal>> confirmed = new LinkedHashMap<>();
        shown.forEach((field, checked) -> {
            if (checked.documentId() != null && verified.contains(checked.documentId())) {
                confirmed.computeIfAbsent(checked.documentId(), id -> new LinkedHashMap<>())
                    .put(field, checked.confidence());
            }
        });
        confirmed.forEach((documentId, fields) -> reviews.confirm(documentId, fields, reviewerId));
        return verified.size();
    }
}
