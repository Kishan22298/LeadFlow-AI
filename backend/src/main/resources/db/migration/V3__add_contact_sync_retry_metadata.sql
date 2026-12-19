-- Track contact synchronization attempts and retry scheduling.

ALTER TABLE contact_sync_state
    ADD COLUMN attempt_count INT NOT NULL DEFAULT 0;

ALTER TABLE contact_sync_state
    ADD COLUMN last_attempt_at TIMESTAMP(6) NULL;

ALTER TABLE contact_sync_state
    ADD COLUMN next_attempt_at TIMESTAMP(6) NULL;

-- Existing unfinished records should become eligible for recovery.
UPDATE contact_sync_state
SET next_attempt_at = CURRENT_TIMESTAMP(6)
WHERE sync_status IN ('PENDING', 'FAILED');

-- Efficiently locate pending and due retry records.
CREATE INDEX idx_contact_sync_due
    ON contact_sync_state (
        institution_id,
        sync_status,
        next_attempt_at
    );