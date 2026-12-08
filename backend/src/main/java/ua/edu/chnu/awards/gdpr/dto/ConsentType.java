package ua.edu.chnu.awards.gdpr.dto;

/**
 * What a consent record is about.
 */
public enum ConsentType {
    /** Acknowledgement of a privacy notice version; processing rests on the public task, GDPR Art. 6(1)(e). */
    DATA_PROCESSING,
    /** Optional: naming the person in rankings and comparisons of unit reports. */
    ANALYTICS
}
