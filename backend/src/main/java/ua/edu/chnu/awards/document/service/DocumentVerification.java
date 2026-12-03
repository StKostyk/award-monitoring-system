package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.LinkedHashMap;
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
 * A verified approval: the read certificates and diplomas of the award become verified and every read field
 * without a reviewer mark is recorded as read right (AC-4.5).
 */
@Component
@RequiredArgsConstructor
public class DocumentVerification {

    private static final Set<DocumentType> CERTIFICATES = EnumSet.of(DocumentType.CERTIFICATE, DocumentType.DIPLOMA);

    private final DocumentRepository documents;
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
        int verified = 0;
        for (Document document : documents.findByAwardIdOrderByUploadedAtAscIdAsc(awardId)) {
            if (CERTIFICATES.contains(document.getType()) && document.verify()) {
                verified++;
                Map<String, BigDecimal> read = new LinkedHashMap<>();
                DocumentReadingUtils.fields(document).forEach((field, reading) -> read.put(field,
                    reading.confidence()));
                reviews.confirm(document.getId(), read, reviewerId);
            }
        }
        return verified;
    }
}
