package ua.edu.chnu.awards.award;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import ua.edu.chnu.awards.award.dto.SharedDocument;
import ua.edu.chnu.awards.award.entity.Award;

/**
 * What awards need from the documents attached to them; implemented by the module that stores the documents.
 */
public interface AwardDocuments {

    /**
     * The number of documents of an award.
     *
     * @param awardId the award
     * @return the count
     */
    long countOf(long awardId);

    /**
     * The number of documents per award; awards without documents are left out.
     *
     * @param awardIds the awards
     * @return the counts by award id
     */
    Map<Long, Long> countsOf(Collection<Long> awardIds);

    /**
     * Which of several awards have a document in the random audit sample, which is never approved in a batch.
     *
     * @param awardIds the awards
     * @return the ids of those awards
     */
    Set<Long> auditedOf(Collection<Long> awardIds);

    /**
     * The documents the owner shows to colleagues, in upload order.
     *
     * @param awardId the award
     * @return the listings
     */
    List<SharedDocument> shownToColleagues(long awardId);

    /**
     * Where the steps of the monotone estimate of document error start, for the review queue in check order: awards
     * whose lowest field probability falls in one step share one estimated error (story 9.7.20).
     *
     * @return the lowest field probabilities where the steps start, highest estimated error first; empty when no
     *         estimate exists and the queue orders by the probability itself
     */
    List<BigDecimal> errorSteps();

    /**
     * Schedules the removal of the stored objects of an award that is being deleted, for after the commit.
     *
     * @param awardId the award
     */
    void releaseObjectsOf(long awardId);

    /**
     * Hides every shown document of an award that is no longer shared, with an audit row each.
     *
     * @param award the award, locked by the caller
     */
    void hideFromColleagues(Award award);

    /**
     * Records, for each read document of an award being submitted, what the owner did with the suggested fields.
     *
     * @param award the award, locked by the caller
     */
    void recordOutcome(Award award);

    /**
     * Compares the submitted title, awarding organisation and date of a pending award with what its certificates
     * and diplomas read, and stores the result on the award.
     *
     * @param award the award, locked by the caller
     */
    void checkDocuments(Award award);

    /**
     * Records a verified approval on the read certificates and diplomas of an award, in the caller's transaction.
     *
     * @param awardId    the award
     * @param reviewerId the reviewer who approved
     * @param marked     true for an approval of this award alone, whose shown fields count as confirmed; false in a
     *                   batch, which verifies the documents without marking their fields
     */
    void verify(long awardId, long reviewerId, boolean marked);
}
