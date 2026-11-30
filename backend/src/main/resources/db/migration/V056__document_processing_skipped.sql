-- V056__document_processing_skipped.sql
-- Description: Document processing (Feature 3.2.2): the status SKIPPED for documents that are not read, every
--              earlier document moves to it, so PENDING means "will be read". The audit trigger leaves
--              parsed_metadata (it holds the recognised text) out of documents rows: the text is erased with the
--              document and appears in no other place.

ALTER TABLE documents DROP CONSTRAINT ck_documents_status;
ALTER TABLE documents ADD CONSTRAINT ck_documents_status CHECK (
    processing_status IN ('PENDING', 'PROCESSING', 'COMPLETED', 'MANUAL_REVIEW', 'FAILED', 'SKIPPED', 'VERIFIED')
);

ALTER TABLE documents DISABLE TRIGGER USER;
UPDATE documents SET processing_status = 'SKIPPED' WHERE processing_status = 'PENDING';
ALTER TABLE documents ENABLE TRIGGER USER;

COMMENT ON COLUMN documents.processing_status IS
    'Reading state: PENDING, PROCESSING, COMPLETED, MANUAL_REVIEW, FAILED, SKIPPED (not read), VERIFIED (Feature 3.3)';
COMMENT ON COLUMN documents.parsed_metadata IS
    'Engine, source, attempts, pages, time, recognised text (at most 20 000 characters) and extracted fields';
COMMENT ON COLUMN documents.confidence_score IS 'Confidence of the reading (0-1); below 0.7 the status is MANUAL_REVIEW';
COMMENT ON COLUMN documents.processed_at IS 'When the reading finished (COMPLETED, MANUAL_REVIEW or FAILED)';

CREATE OR REPLACE FUNCTION fn_audit_trigger()
RETURNS TRIGGER AS $$
DECLARE
    v_old_values JSONB := NULL;
    v_new_values JSONB := NULL;
    v_changed_fields TEXT[] := NULL;
    v_user_id BIGINT := NULL;
    v_correlation_id UUID := NULL;
    v_key TEXT;
BEGIN
    BEGIN
        v_user_id := NULLIF(current_setting('app.current_user_id', TRUE), '')::BIGINT;
    EXCEPTION WHEN OTHERS THEN
        v_user_id := NULL;
    END;

    BEGIN
        v_correlation_id := NULLIF(current_setting('app.correlation_id', TRUE), '')::UUID;
    EXCEPTION WHEN OTHERS THEN
        v_correlation_id := NULL;
    END;

    IF TG_OP = 'INSERT' THEN
        v_new_values := to_jsonb(NEW);
    ELSIF TG_OP = 'UPDATE' THEN
        v_old_values := to_jsonb(OLD);
        v_new_values := to_jsonb(NEW);
    ELSIF TG_OP = 'DELETE' THEN
        v_old_values := to_jsonb(OLD);
    END IF;

    IF TG_TABLE_NAME = 'users' THEN
        v_old_values := v_old_values - 'password_hash';
        v_new_values := v_new_values - 'password_hash';
    ELSIF TG_TABLE_NAME = 'legal_holds' THEN
        v_old_values := v_old_values - 'reason' - 'lift_reason';
        v_new_values := v_new_values - 'reason' - 'lift_reason';
    ELSIF TG_TABLE_NAME = 'documents' THEN
        v_old_values := v_old_values - 'parsed_metadata';
        v_new_values := v_new_values - 'parsed_metadata';
    END IF;

    IF TG_OP = 'UPDATE' THEN
        SELECT ARRAY_AGG(key)
        INTO v_changed_fields
        FROM (
            SELECT key
            FROM jsonb_each(v_old_values)
            WHERE v_new_values->key IS DISTINCT FROM v_old_values->key
        ) AS changed;
    END IF;

    v_key := CASE TG_TABLE_NAME
        WHEN 'users' THEN 'user_id'
        WHEN 'organizations' THEN 'org_id'
        WHEN 'user_roles' THEN 'user_role_id'
        WHEN 'award_categories' THEN 'category_id'
        WHEN 'awards' THEN 'award_id'
        WHEN 'documents' THEN 'document_id'
        WHEN 'award_requests' THEN 'request_id'
        WHEN 'review_decisions' THEN 'decision_id'
        WHEN 'consent_records' THEN 'consent_id'
        WHEN 'notifications' THEN 'notification_id'
        WHEN 'notification_preferences' THEN 'preference_id'
        WHEN 'legal_holds' THEN 'hold_id'
        WHEN 'erasure_requests' THEN 'request_id'
        ELSE 'id'
    END;

    INSERT INTO audit_logs (
        user_id,
        action_type,
        entity_type,
        entity_id,
        old_values,
        new_values,
        changed_fields,
        correlation_id,
        created_at
    ) VALUES (
        v_user_id,
        TG_OP,
        TG_TABLE_NAME,
        (COALESCE(v_new_values, v_old_values)->>v_key)::BIGINT,
        v_old_values,
        v_new_values,
        v_changed_fields,
        v_correlation_id,
        CURRENT_TIMESTAMP
    );

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    ELSE
        RETURN NEW;
    END IF;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, public, pg_temp;
