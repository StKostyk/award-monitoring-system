-- The field model version a stored document check was computed with (3.4.4, AC-4.3).
ALTER TABLE awards
    ADD COLUMN document_check_model VARCHAR(16) NULL;

COMMENT ON COLUMN awards.document_check_model IS 'Fingerprint of the field model the check used, off while the model is off; null before 3.4.4';
