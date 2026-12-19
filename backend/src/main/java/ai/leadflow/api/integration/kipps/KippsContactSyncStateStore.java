package ai.leadflow.api.integration.kipps;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class KippsContactSyncStateStore {

    private static final String PROVIDER = "KIPPS";

    private static final int MAX_ATTEMPTS = 5;
    private static final long ATTEMPT_LEASE_SECONDS = 300L;

    private final JdbcTemplate jdbcTemplate;

    public KippsContactSyncStateStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<ContactSyncState> find(
            String institutionId,
            String leadId
    ) {
        validateIdentifiers(institutionId, leadId);

        return jdbcTemplate.query("""
                SELECT external_contact_id,
                       sync_status,
                       last_synced_at,
                       last_error_code
                FROM contact_sync_state
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = ?
                """,
                (rs, rowNum) -> new ContactSyncState(
                        rs.getString("external_contact_id"),
                        rs.getString("sync_status"),
                        rs.getTimestamp("last_synced_at"),
                        rs.getString("last_error_code")
                ),
                institutionId,
                leadId,
                PROVIDER
        ).stream().findFirst();
    }

    /**
     * Creates a pending record when absent, or resets an existing
     * non-disabled record for a new synchronization request.
     *
     * A new request resets the retry counter and becomes immediately
     * eligible for synchronization.
     *
     * Returns false when synchronization has been disabled.
     */
    public boolean markPending(
            String institutionId,
            String leadId
    ) {
        validateIdentifiers(institutionId, leadId);

        try {
            jdbcTemplate.update("""
                    INSERT INTO contact_sync_state (
                        id,
                        institution_id,
                        lead_id,
                        provider,
                        sync_status,
                        attempt_count,
                        next_attempt_at,
                        created_at,
                        updated_at
                    )
                    VALUES (?, ?, ?, ?, 'PENDING', 0,
                            CURRENT_TIMESTAMP(6),
                            CURRENT_TIMESTAMP(6),
                            CURRENT_TIMESTAMP(6))
                    """,
                    UUID.randomUUID().toString(),
                    institutionId,
                    leadId,
                    PROVIDER
            );
        } catch (DuplicateKeyException ignored) {
            // The lead already has a synchronization record.
        }

        int updated = jdbcTemplate.update("""
                UPDATE contact_sync_state
                SET sync_status = 'PENDING',
                    attempt_count = 0,
                    last_attempt_at = NULL,
                    next_attempt_at = CURRENT_TIMESTAMP(6),
                    last_error_code = NULL,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = ?
                  AND sync_status <> 'DISABLED'
                """,
                institutionId,
                leadId,
                PROVIDER
        );

        return updated == 1;
    }

    /**
     * Atomically claims one synchronization attempt.
     *
     * The lease prevents another worker from claiming the same record
     * while an external request is in progress. If the process crashes,
     * the record becomes eligible again after the lease expires.
     */
    public boolean claimAttempt(
            String institutionId,
            String leadId
    ) {
        validateIdentifiers(institutionId, leadId);

        Timestamp leaseExpiry = Timestamp.from(
                Instant.now().plusSeconds(ATTEMPT_LEASE_SECONDS)
        );

        int updated = jdbcTemplate.update("""
                UPDATE contact_sync_state
                SET sync_status = 'PENDING',
                    attempt_count = attempt_count + 1,
                    last_attempt_at = CURRENT_TIMESTAMP(6),
                    next_attempt_at = ?,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = ?
                  AND attempt_count < ?
                  AND (
                      (
                          sync_status = 'PENDING'
                          AND (
                              next_attempt_at IS NULL
                              OR next_attempt_at <= CURRENT_TIMESTAMP(6)
                          )
                      )
                      OR
                      (
                          sync_status = 'FAILED'
                          AND next_attempt_at IS NOT NULL
                          AND next_attempt_at <= CURRENT_TIMESTAMP(6)
                      )
                  )
                """,
                leaseExpiry,
                institutionId,
                leadId,
                PROVIDER,
                MAX_ATTEMPTS
        );

        return updated == 1;
    }

    /**
     * Returns pending or retryable failed leads that are currently due.
     *
     * Permanently failed records have a NULL next_attempt_at and are
     * therefore excluded.
     */
    public List<String> findDueLeadIds(
            String institutionId,
            int limit
    ) {
        if (institutionId == null || institutionId.isBlank()) {
            throw new IllegalArgumentException(
                    "Institution ID is required."
            );
        }

        if (limit <= 0) {
            throw new IllegalArgumentException(
                    "Limit must be greater than zero."
            );
        }

        int safeLimit = Math.min(limit, 1000);

        return jdbcTemplate.query("""
                SELECT lead_id
                FROM contact_sync_state
                WHERE institution_id = ?
                  AND provider = ?
                  AND attempt_count < ?
                  AND (
                      (
                          sync_status = 'PENDING'
                          AND (
                              next_attempt_at IS NULL
                              OR next_attempt_at <= CURRENT_TIMESTAMP(6)
                          )
                      )
                      OR
                      (
                          sync_status = 'FAILED'
                          AND next_attempt_at IS NOT NULL
                          AND next_attempt_at <= CURRENT_TIMESTAMP(6)
                      )
                  )
                ORDER BY
                    CASE
                        WHEN next_attempt_at IS NULL THEN 0
                        ELSE 1
                    END,
                    next_attempt_at,
                    created_at
                LIMIT ?
                """,
                (rs, rowNum) -> rs.getString("lead_id"),
                institutionId,
                PROVIDER,
                MAX_ATTEMPTS,
                safeLimit
        );
    }

    public void markSynced(
            String institutionId,
            String leadId,
            String externalContactId
    ) {
        validateIdentifiers(institutionId, leadId);

        if (externalContactId == null || externalContactId.isBlank()) {
            throw new IllegalArgumentException(
                    "External Kipps contact ID is required."
            );
        }

        int updated = jdbcTemplate.update("""
                UPDATE contact_sync_state
                SET external_contact_id = ?,
                    sync_status = 'SYNCED',
                    last_synced_at = CURRENT_TIMESTAMP(6),
                    next_attempt_at = NULL,
                    last_error_code = NULL,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = ?
                  AND sync_status <> 'DISABLED'
                """,
                externalContactId,
                institutionId,
                leadId,
                PROVIDER
        );

        if (updated != 1) {
            throw new IllegalStateException(
                    "Contact synchronization state was not updated. "
                            + "The record may be missing or disabled."
            );
        }
    }

    /**
     * Compatibility overload. Treats the failure as retryable.
     */
    public void markFailed(
            String institutionId,
            String leadId,
            String errorCode
    ) {
        markFailed(institutionId, leadId, errorCode, true);
    }

    /**
     * Records a synchronization failure.
     *
     * Retryable failures use exponential backoff:
     * attempt 1 -> 30 seconds
     * attempt 2 -> 60 seconds
     * attempt 3 -> 120 seconds
     * attempt 4 -> 240 seconds
     *
     * Non-retryable failures and exhausted attempts get no next attempt.
     */
    public void markFailed(
            String institutionId,
            String leadId,
            String errorCode,
            boolean retryable
    ) {
        validateIdentifiers(institutionId, leadId);

        String safeErrorCode = normalizeErrorCode(errorCode);

        Integer attemptCount;

        try {
            attemptCount = jdbcTemplate.queryForObject("""
                    SELECT attempt_count
                    FROM contact_sync_state
                    WHERE institution_id = ?
                      AND lead_id = ?
                      AND provider = ?
                    """,
                    Integer.class,
                    institutionId,
                    leadId,
                    PROVIDER
            );
        } catch (EmptyResultDataAccessException ignored) {
            return;
        }

        if (attemptCount == null) {
            attemptCount = 0;
        }

        Timestamp nextAttemptAt = null;

        if (retryable && attemptCount < MAX_ATTEMPTS) {
            int effectiveAttempt = Math.max(1, attemptCount);

            long delaySeconds = switch (effectiveAttempt) {
                case 1 -> 30L;
                case 2 -> 60L;
                case 3 -> 120L;
                default -> 240L;
            };

            nextAttemptAt = Timestamp.from(
                    Instant.now().plusSeconds(delaySeconds)
            );
        }

        jdbcTemplate.update("""
                UPDATE contact_sync_state
                SET sync_status = 'FAILED',
                    last_error_code = ?,
                    next_attempt_at = ?,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = ?
                  AND sync_status <> 'DISABLED'
                """,
                safeErrorCode,
                nextAttemptAt,
                institutionId,
                leadId,
                PROVIDER
        );
    }

    public void markDisabled(
            String institutionId,
            String leadId
    ) {
        validateIdentifiers(institutionId, leadId);

        jdbcTemplate.update("""
                UPDATE contact_sync_state
                SET sync_status = 'DISABLED',
                    next_attempt_at = NULL,
                    last_error_code = NULL,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = ?
                """,
                institutionId,
                leadId,
                PROVIDER
        );
    }

    private String normalizeErrorCode(String errorCode) {

        if (errorCode == null || errorCode.isBlank()) {
            return "SYNC_FAILED";
        }

        String normalized = errorCode
                .toUpperCase()
                .replaceAll("[^A-Z0-9_]", "_");

        return normalized.length() > 80
                ? normalized.substring(0, 80)
                : normalized;
    }

    private void validateIdentifiers(
            String institutionId,
            String leadId
    ) {
        if (institutionId == null || institutionId.isBlank()
                || leadId == null || leadId.isBlank()) {
            throw new IllegalArgumentException(
                    "Institution ID and lead ID are required."
            );
        }
    }

    public record ContactSyncState(
            String externalContactId,
            String syncStatus,
            Timestamp lastSyncedAt,
            String lastErrorCode
    ) {}
}