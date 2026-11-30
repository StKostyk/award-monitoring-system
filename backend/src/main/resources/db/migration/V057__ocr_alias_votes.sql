-- ============================================================================
-- V057: Learned issuer aliases (Feature 3.2, story 3.2.5)
-- ============================================================================
-- When an owner submits an award whose awarding organisation differs from the
-- one suggested by the reading of its certificate, the normalised suggestion
-- and the submitted value are kept as that owner's vote. A later reading uses
-- the owner's own vote at once and another value once two owners voted for it.
-- One vote per owner and recognised text; a newer correction replaces it.
-- Personal data: exported and deleted by the account erasure. No audit trigger.
-- ============================================================================

CREATE TABLE ocr_alias_votes (
    vote_id     BIGSERIAL PRIMARY KEY,
    field       VARCHAR(30)  NOT NULL,
    recognised  VARCHAR(500) NOT NULL,
    value       VARCHAR(255) NOT NULL,
    user_id     BIGINT       NOT NULL REFERENCES users (user_id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_ocr_alias_votes_field CHECK (field IN ('AWARDING_ORGANIZATION')),
    CONSTRAINT uk_ocr_alias_votes_field_recognised_user UNIQUE (field, recognised, user_id)
);

CREATE INDEX idx_ocr_alias_votes_field_recognised ON ocr_alias_votes (field, recognised);

COMMENT ON TABLE ocr_alias_votes IS 'Corrections of suggested certificate fields, one per owner and recognised text (Feature 3.2.5)';
COMMENT ON COLUMN ocr_alias_votes.field IS 'The corrected field; only AWARDING_ORGANIZATION';
COMMENT ON COLUMN ocr_alias_votes.recognised IS 'The suggestion as read, normalised (NFC, lower case, folded quotes, single spaces)';
COMMENT ON COLUMN ocr_alias_votes.value IS 'The value the owner submitted instead';
COMMENT ON COLUMN ocr_alias_votes.created_at IS 'When the vote was cast or last replaced';
