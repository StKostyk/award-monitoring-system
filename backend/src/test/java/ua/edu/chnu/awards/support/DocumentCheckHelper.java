package ua.edu.chnu.awards.support;

import java.util.Objects;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Rows of the document check written directly for functional tests: a read certificate of an award and the
 * department a secretary of a faculty reviews.
 */
public final class DocumentCheckHelper {

    private static final String CERTIFICATE = """
        insert into documents (award_id, file_name, file_type, file_size, storage_bucket, storage_key, uploaded_by,
                               document_type, processing_status, confidence_score, parsed_metadata)
        select award_id, 'cert.pdf', 'PDF', 1024, 'awards', ?, user_id, 'CERTIFICATE', 'COMPLETED',
               cast(? as numeric), cast(? as jsonb)
          from awards where award_id = ?
        returning document_id
        """;

    private DocumentCheckHelper() {
    }

    /**
     * Inserts a certificate of an award, uploaded by its owner, as a finished reading.
     *
     * @param jdbc       template of the test database
     * @param awardId    the award
     * @param storageKey the object key, unique per test class
     * @param score      the overall confidence of the reading
     * @param reading    the parsed metadata as JSON
     * @return the document id
     */
    public static long certificate(JdbcTemplate jdbc, long awardId, String storageKey, String score, String reading) {
        return Objects.requireNonNull(jdbc.queryForObject(CERTIFICATE, Long.class, storageKey, score, reading,
            awardId));
    }

    /**
     * The first active department of a faculty.
     *
     * @param jdbc      template of the test database
     * @param facultyId the faculty
     * @return the department id
     */
    public static long departmentOf(JdbcTemplate jdbc, long facultyId) {
        return Objects.requireNonNull(jdbc.queryForObject("select min(org_id) from organizations"
            + " where parent_org_id = ? and org_type = 'DEPARTMENT' and is_active", Long.class, facultyId));
    }
}
