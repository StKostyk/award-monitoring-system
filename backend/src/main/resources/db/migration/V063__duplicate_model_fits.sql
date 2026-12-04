-- ============================================================================
-- V063: Probabilistic duplicate detection (Feature 3.4, story 3.4.6)
-- ============================================================================
-- One row per run of the weekly fit of the Fellegi-Sunter duplicate model: the
-- class weights and level probabilities estimated by EM on the candidate pairs
-- of the database (source EM), or the parameters shipped in
-- duplicate-model.json while there are too few pairs (source SHIPPED).
-- Aggregates only, no award or person. The latest row is in force; without a
-- row the shipped parameters are used. No seed, no audit trigger. Trigram
-- indexes on the lower-cased titles serve the candidate prefilter (title
-- similarity of at least 0.3 by the pg_trgm % operator).
-- ============================================================================

CREATE TABLE duplicate_model_fits (
    fit_id         BIGSERIAL PRIMARY KEY,
    source         VARCHAR(10)      NOT NULL,
    pairs          INTEGER          NOT NULL,
    match_share    NUMERIC(6, 5)    NOT NULL,
    parameters     JSONB            NOT NULL,
    iterations     INTEGER          NOT NULL,
    log_likelihood DOUBLE PRECISION NULL,
    fitted_at      TIMESTAMPTZ      NOT NULL DEFAULT now(),
    CONSTRAINT ck_duplicate_model_fits_source CHECK (source IN ('EM', 'SHIPPED')),
    CONSTRAINT ck_duplicate_model_fits_counts CHECK (pairs >= 0 AND iterations >= 0),
    CONSTRAINT ck_duplicate_model_fits_share CHECK (match_share BETWEEN 0 AND 1)
);

CREATE INDEX idx_duplicate_model_fits_fitted ON duplicate_model_fits (fitted_at DESC);

COMMENT ON TABLE duplicate_model_fits IS 'Parameters of the duplicate model, one per weekly fit (Feature 3.4.6)';
COMMENT ON COLUMN duplicate_model_fits.source IS 'EM: fitted on the candidate pairs of the database; SHIPPED: duplicate-model.json';
COMMENT ON COLUMN duplicate_model_fits.pairs IS 'Candidate pairs the parameters were fitted on';
COMMENT ON COLUMN duplicate_model_fits.match_share IS 'Weight of the duplicate class';
COMMENT ON COLUMN duplicate_model_fits.parameters IS 'Classes, class weights and level probabilities per comparison field';
COMMENT ON COLUMN duplicate_model_fits.iterations IS 'EM iterations; 0 for shipped parameters';
COMMENT ON COLUMN duplicate_model_fits.log_likelihood IS 'Final log-likelihood of the fit; null for shipped parameters';

CREATE INDEX idx_awards_title_lower_trgm ON awards USING GIN (lower(title) gin_trgm_ops);
CREATE INDEX idx_awards_title_uk_lower_trgm ON awards USING GIN (lower(title_uk) gin_trgm_ops);
