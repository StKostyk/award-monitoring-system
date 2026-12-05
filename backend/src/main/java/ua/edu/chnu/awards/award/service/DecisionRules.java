package ua.edu.chnu.awards.award.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import ua.edu.chnu.awards.award.AwardDocuments;
import ua.edu.chnu.awards.award.dto.ReviewDecisionRequest;
import ua.edu.chnu.awards.award.dto.ReviewDecisionRequest.Decision;
import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.award.entity.AwardStatus;
import ua.edu.chnu.awards.common.web.ApiProblemException;
import ua.edu.chnu.awards.common.web.FieldViolation;

import lombok.RequiredArgsConstructor;

/**
 * What a decision body must hold: a decision and the request version, a comment to return or reject of at most
 * {@value #MAX_COMMENT} characters, and documents behind a "documents verified" approval.
 */
@Component
@RequiredArgsConstructor
public class DecisionRules {

    /** Longest reviewer comment. */
    public static final int MAX_COMMENT = 2000;

    private static final String COMMENT = "comment";

    private final AwardDocuments documents;

    /**
     * Refuses an incomplete decision.
     *
     * @param body the decision
     * @throws ApiProblemException 422 {@code validation-failed} naming every missing or invalid field
     */
    public void check(ReviewDecisionRequest body) {
        refuse(violations(body.decision(), body.comment(), body.requestVersion() == null));
    }

    /**
     * Refuses a decision and comment that no request could take, before any request version is looked at.
     *
     * @param decision the decision
     * @param comment  the comment, may be null
     * @throws ApiProblemException 422 {@code validation-failed} naming every missing or invalid field
     */
    public void checkDecision(Decision decision, String comment) {
        refuse(violations(decision, comment, false));
    }

    private static List<FieldViolation> violations(Decision decision, String comment, boolean versionMissing) {
        List<FieldViolation> violations = new ArrayList<>();
        if (decision == null) {
            violations.add(new FieldViolation("decision", "required", "The decision is required"));
        }
        if (versionMissing) {
            violations.add(new FieldViolation("requestVersion", "required", "The version last read is required"));
        }
        boolean needsComment = decision == Decision.REJECT || decision == Decision.RETURN;
        if (needsComment && (comment == null || comment.isBlank())) {
            violations.add(new FieldViolation(COMMENT, "required", "A comment is required to return or reject"));
        } else if (comment != null && comment.strip().length() > MAX_COMMENT) {
            violations.add(new FieldViolation(COMMENT, "too-long", "The comment is longer than " + MAX_COMMENT));
        }
        return violations;
    }

    private static void refuse(List<FieldViolation> violations) {
        if (!violations.isEmpty()) {
            throw ApiProblemException.validationFailed("The decision cannot be applied", violations);
        }
    }

    /**
     * Refuses a "documents verified" approval of an award without documents.
     *
     * @param awardId the award
     * @param body    the decision
     * @throws ApiProblemException 422 {@code validation-failed} on {@code verified}
     */
    public void checkVerified(long awardId, ReviewDecisionRequest body) {
        if (body.isVerified() && documents.countOf(awardId) == 0) {
            throw ApiProblemException.validationFailed("The award has no documents to verify",
                List.of(new FieldViolation("verified", "no-documents", "The award has no documents to verify")));
        }
    }

    /**
     * Records a "documents verified" approval: the badge on the award and the verified documents (AC-4.5), only
     * when the approval completes the award; an approval that passes the request on verifies nothing.
     *
     * @param award    the award, locked by the caller, with the status of this decision
     * @param body     the decision
     * @param callerId the reviewer
     */
    public void recordVerified(Award award, ReviewDecisionRequest body, long callerId) {
        if (body.isVerified() && body.decision() == Decision.APPROVE && award.getStatus() == AwardStatus.APPROVED) {
            award.setVerificationBadge(true);
            documents.verify(award.getId(), callerId);
        }
    }

    /**
     * The comment without surrounding blanks.
     *
     * @param body the decision
     * @return the comment, null when blank or absent
     */
    public static String comment(ReviewDecisionRequest body) {
        return body.comment() == null || body.comment().isBlank() ? null : body.comment().strip();
    }
}
