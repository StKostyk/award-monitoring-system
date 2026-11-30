package ua.edu.chnu.awards.document.entity;

/**
 * Where the reading of a document stands (Feature 3.2): certificates and diplomas are read after the upload, other
 * documents are skipped.
 */
public enum DocumentProcessingStatus {
    /** Queued: the engine will read it. */
    PENDING,
    /** An attempt has started; a restart leaves it here and the retry reads it again. */
    PROCESSING,
    /** Read with every field at or above the confidence threshold. */
    COMPLETED,
    /** Read, but the owner should check the suggestions. */
    MANUAL_REVIEW,
    /** The engine refused the file or stayed unreachable for every attempt. */
    FAILED,
    /** Not read: not a certificate or diploma, uploaded before 3.2, or reading switched off. */
    SKIPPED,
    /** Confirmed by a reviewer (Feature 3.3). */
    VERIFIED;

    /**
     * Whether a reading is still due: a delivered event of a document in any other status changes nothing.
     *
     * @return true for {@link #PENDING} and {@link #PROCESSING}
     */
    public boolean isDue() {
        return this == PENDING || this == PROCESSING;
    }
}
