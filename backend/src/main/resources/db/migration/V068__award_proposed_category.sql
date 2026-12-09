-- V068__award_proposed_category.sql
-- Description: A category proposed by the person entering an award when none of the catalogue fits (9.2.19)
-- Author: Stefan Kostyk

-- The award carries the root category of the closest level while the proposal waits, so analytics count it at
-- that level; an administrator adds the proposed category or maps it to an existing one, which clears both columns.
ALTER TABLE awards
    ADD COLUMN proposed_category VARCHAR(100),
    ADD COLUMN proposed_category_note VARCHAR(500),
    ADD CONSTRAINT ck_awards_proposed_category
        CHECK (proposed_category IS NOT NULL OR proposed_category_note IS NULL);

CREATE INDEX idx_awards_proposed_category ON awards (lower(proposed_category))
    WHERE proposed_category IS NOT NULL;

COMMENT ON COLUMN awards.proposed_category IS 'Category name proposed when none of the catalogue fits; cleared once settled';
COMMENT ON COLUMN awards.proposed_category_note IS 'Optional note to the administrator about the proposed category';
