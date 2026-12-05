package ua.edu.chnu.awards.common;

/**
 * Keys of the transaction-scoped advisory locks that keep a scheduled model job to one run at a time across
 * instances, and the query that takes one; the concurrency tests queue on the same keys.
 */
public final class AdvisoryLockUtils {

    /** The weekly fit of the duplicate model (3.4.6). */
    public static final String DUPLICATE_FIT = "duplicate-fit";

    /** The nightly calibration of the document check threshold (3.4.5). */
    public static final String OCR_RISK = "ocr-risk";

    private AdvisoryLockUtils() {
    }

    /**
     * A query that waits for the lock of the key and holds it until the transaction ends; it returns one row, so
     * it runs through {@code queryForObject} with a {@code Long} result.
     *
     * @param key one of the keys of this class
     * @return the SQL text
     */
    public static String transactionLock(String key) {
        return "select count(*) from (select pg_advisory_xact_lock(hashtext('" + key + "'))) l";
    }
}
