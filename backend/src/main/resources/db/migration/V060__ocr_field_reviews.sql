-- ============================================================================
-- V060: Reviewer marks on read certificate fields (Feature 3.3, story 3.3.4)
-- ============================================================================
-- A reviewer who may decide the open request marks the fields a certificate
-- or diploma read wrong (flagged rows); a verified approval adds an unflagged
-- row for every other read field. The rows are the labels of the field model
-- and the threshold guarantee of Feature 3.4. One row per document and field;
-- no recognised content, only the field key, the confidence shown and the flag.
-- Personal data of the reviewer: exported; the reviewer becomes null on the
-- account erasure. Rows go with the document. No audit trigger.
-- ============================================================================

CREATE TABLE ocr_field_reviews (
    review_id    BIGSERIAL PRIMARY KEY,
    document_id  BIGINT        NOT NULL REFERENCES documents (document_id) ON DELETE CASCADE,
    field        VARCHAR(30)   NOT NULL,
    confidence   NUMERIC(5, 4) NOT NULL,
    flagged      BOOLEAN       NOT NULL,
    reviewer_id  BIGINT        NULL REFERENCES users (user_id) ON DELETE SET NULL,
    reviewed_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_ocr_field_reviews_field
        CHECK (field IN ('titleUk', 'descriptionUk', 'awardingOrganization', 'awardDate')),
    CONSTRAINT ck_ocr_field_reviews_confidence CHECK (confidence BETWEEN 0 AND 1),
    CONSTRAINT uk_ocr_field_reviews_document_field UNIQUE (document_id, field)
);

CREATE INDEX idx_ocr_field_reviews_field_reviewed ON ocr_field_reviews (field, reviewed_at);
CREATE INDEX idx_ocr_field_reviews_reviewer ON ocr_field_reviews (reviewer_id);

COMMENT ON TABLE ocr_field_reviews IS 'Reviewer marks on read certificate fields, one per document and field (Feature 3.3.4)';
COMMENT ON COLUMN ocr_field_reviews.field IS 'The read field: titleUk, descriptionUk, awardingOrganization or awardDate';
COMMENT ON COLUMN ocr_field_reviews.confidence IS 'The confidence of the reading the reviewer was shown';
COMMENT ON COLUMN ocr_field_reviews.flagged IS 'True when the reviewer marked the reading wrong';
COMMENT ON COLUMN ocr_field_reviews.reviewer_id IS 'Who marked or verified last; null after the account erasure';
COMMENT ON COLUMN ocr_field_reviews.reviewed_at IS 'When the row was written or last replaced';
