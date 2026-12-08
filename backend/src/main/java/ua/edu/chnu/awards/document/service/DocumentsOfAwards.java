package ua.edu.chnu.awards.document.service;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import ua.edu.chnu.awards.award.AwardDocuments;
import ua.edu.chnu.awards.award.dto.SharedDocument;
import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.document.dto.ErrorStep;
import ua.edu.chnu.awards.document.entity.Document;
import ua.edu.chnu.awards.document.repository.DocumentCount;
import ua.edu.chnu.awards.document.repository.DocumentRepository;

import lombok.RequiredArgsConstructor;

/**
 * Answers the award workflow's questions about attached documents.
 */
@Component
@RequiredArgsConstructor
public class DocumentsOfAwards implements AwardDocuments {

    private final DocumentRepository documents;
    private final DocumentService service;
    private final DocumentSharing sharing;
    private final CorrectionRecorder corrections;
    private final DocumentCheck check;
    private final DocumentVerification verification;
    private final RiskThresholds thresholds;

    @Override
    @Transactional(readOnly = true)
    public long countOf(long awardId) {
        return documents.countByAwardId(awardId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> countsOf(Collection<Long> awardIds) {
        return documents.countByAwardIds(awardIds).stream()
            .collect(Collectors.toMap(DocumentCount::awardId, DocumentCount::count));
    }

    @Override
    public Set<Long> auditedOf(Collection<Long> awardIds) {
        return awardIds.isEmpty() ? Set.of() : Set.copyOf(documents.findAuditedAwardIds(awardIds));
    }

    @Override
    @Transactional(readOnly = true)
    public List<SharedDocument> shownToColleagues(long awardId) {
        return documents.findByAwardIdAndShownToColleaguesTrueOrderByUploadedAtAscIdAsc(awardId).stream()
            .map(DocumentsOfAwards::listing).toList();
    }

    @Override
    public List<BigDecimal> errorSteps() {
        return thresholds.errorSteps().stream().map(ErrorStep::from).toList();
    }

    @Override
    public void releaseObjectsOf(long awardId) {
        service.releaseObjectsOf(awardId);
    }

    @Override
    public void hideFromColleagues(Award award) {
        sharing.clear(award);
    }

    @Override
    public void recordOutcome(Award award) {
        corrections.record(award);
    }

    @Override
    public void verify(long awardId, long reviewerId, boolean marked) {
        verification.verify(awardId, reviewerId, marked);
    }

    @Override
    public void checkDocuments(Award award) {
        check.refresh(award);
    }

    private static SharedDocument listing(Document document) {
        return new SharedDocument(document.getId(), document.getFileName(), document.getType().name(),
            document.getMimeType(), document.getSize(), document.getDescription());
    }
}
