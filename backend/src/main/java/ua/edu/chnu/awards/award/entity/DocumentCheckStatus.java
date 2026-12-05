package ua.edu.chnu.awards.award.entity;

/**
 * How the submitted fields of an award compare with its read certificates and diplomas
 * ({@code awards.document_check}).
 */
public enum DocumentCheckStatus {
    /** Title, issuer and date match the documents at their thresholds. */
    MATCHES,
    /** A field differs, reads below its threshold or was not found, or every certificate failed. */
    CHECK,
    /** A certificate or diploma is still being read. */
    PENDING
}
