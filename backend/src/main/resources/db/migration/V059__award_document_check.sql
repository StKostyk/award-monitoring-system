-- How the submitted fields of an award compare with what its certificates and diplomas read (3.3.3, AC-3.2).
ALTER TABLE awards
    ADD COLUMN document_check VARCHAR(10) NULL,
    ADD COLUMN document_confidence NUMERIC(5, 4) NULL,
    ADD CONSTRAINT ck_awards_document_check CHECK (document_check IN ('MATCHES', 'CHECK', 'PENDING')),
    ADD CONSTRAINT ck_awards_document_confidence CHECK (document_confidence BETWEEN 0 AND 1);

CREATE INDEX ix_awards_document_check ON awards (document_check, document_confidence);

COMMENT ON COLUMN awards.document_check IS 'MATCHES, CHECK or PENDING against the read certificates and diplomas; null without one';
COMMENT ON COLUMN awards.document_confidence IS 'Lowest reading confidence among the compared fields; null without a reading';
COMMENT ON INDEX ix_awards_document_check IS 'Reviewer queue filter and order by the document check';
