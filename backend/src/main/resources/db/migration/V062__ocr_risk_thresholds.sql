-- ============================================================================
-- V062: Document check threshold with an error guarantee (Feature 3.4, story 3.4.5)
-- ============================================================================
-- One row per run of the calibration job: the threshold on the lowest field
-- probability chosen by Learn-then-Test, the bound it guarantees (epsilon with
-- probability 1 - delta), where the calibration units came from and the tested
-- curve. Aggregates only, no document or person. The latest row is in force;
-- without a row the counts shipped with the field model are used. No seed, no
-- audit trigger (the job writes OCR_THRESHOLD_COMPUTED when the value changes).
-- ============================================================================

CREATE TABLE ocr_risk_thresholds (
    computation_id BIGSERIAL PRIMARY KEY,
    threshold      NUMERIC(3, 2) NOT NULL,
    epsilon        NUMERIC(4, 3) NOT NULL,
    delta          NUMERIC(4, 3) NOT NULL,
    source         VARCHAR(10)   NOT NULL,
    units          INTEGER       NOT NULL,
    errors         INTEGER       NOT NULL,
    curve          JSONB         NOT NULL,
    computed_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_ocr_risk_thresholds_threshold CHECK (threshold BETWEEN 0.50 AND 1.00),
    CONSTRAINT ck_ocr_risk_thresholds_source CHECK (source IN ('MARKS', 'SHIPPED')),
    CONSTRAINT ck_ocr_risk_thresholds_counts CHECK (units >= 0 AND errors BETWEEN 0 AND units)
);

CREATE INDEX idx_ocr_risk_thresholds_computed ON ocr_risk_thresholds (computed_at DESC);

COMMENT ON TABLE ocr_risk_thresholds IS 'Document check thresholds chosen by Learn-then-Test, one per calibration run (Feature 3.4.5)';
COMMENT ON COLUMN ocr_risk_thresholds.threshold IS 'Lowest field probability an award needs for MATCHES; 1 when no tested value passed';
COMMENT ON COLUMN ocr_risk_thresholds.units IS 'Calibration documents (n)';
COMMENT ON COLUMN ocr_risk_thresholds.errors IS 'Documents at or above the threshold with a wrong field (k at the threshold)';
COMMENT ON COLUMN ocr_risk_thresholds.curve IS 'Every tested threshold with its units, errors and p-value';
