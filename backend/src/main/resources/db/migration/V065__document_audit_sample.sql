-- The audit sample of story 3.4.18: each uploaded certificate or diploma joins it with a fixed probability drawn at
-- upload, independent of its reading; documents in it are never approved in a batch, and only their reviewer marks
-- calibrate the document check threshold. Documents uploaded before stay outside the sample.
ALTER TABLE documents ADD COLUMN audit_sample BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_documents_audit_sample ON documents (award_id) WHERE audit_sample;

COMMENT ON COLUMN documents.audit_sample IS
    'In the random audit sample: reviewed one by one, never in a batch; its marks calibrate the threshold (3.4.18)';
