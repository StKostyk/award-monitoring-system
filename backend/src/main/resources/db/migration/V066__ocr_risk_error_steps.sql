-- Story 9.7.20: each threshold run also stores the monotone (pool-adjacent-violators) estimate of document error
-- over the calibration documents it used; the review queue in check order ranks CHECK documents by it. Runs stored
-- before have none, and the estimate then comes from the counts shipped with the field model.
ALTER TABLE ocr_risk_thresholds ADD COLUMN error_steps JSONB;

COMMENT ON COLUMN ocr_risk_thresholds.error_steps IS
    'Monotone estimate of document error: steps {from, units, wrong}, lowest probability first (9.7.20)';
