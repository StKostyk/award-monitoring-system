-- Story 9.7.21: once the reviewer marks reach the configured size, the threshold bounds the share of wrong documents
-- among the MATCHES ones (CONDITIONAL, Bonferroni over the tested thresholds) instead of the joint share (JOINT).
-- Every run stored before used the joint walk.
ALTER TABLE ocr_risk_thresholds ADD COLUMN guarantee VARCHAR(11) NOT NULL DEFAULT 'JOINT';

ALTER TABLE ocr_risk_thresholds ADD CONSTRAINT ck_ocr_risk_thresholds_guarantee
    CHECK (guarantee IN ('JOINT', 'CONDITIONAL'));

COMMENT ON COLUMN ocr_risk_thresholds.guarantee IS
    'Which share epsilon bounds: JOINT (MATCHES and wrong) or CONDITIONAL (wrong among MATCHES) (9.7.21)';
