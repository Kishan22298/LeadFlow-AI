package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.lead.Lead;
import ai.leadflow.api.lead.LeadCreationCommand;
import ai.leadflow.api.lead.LeadService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "leadflow.integrations.kipps.worker.enabled=false"
})
@ActiveProfiles("test")
class KippsContactSyncStateStoreTest {

    private static final AtomicInteger PHONE_SEQUENCE =
            new AtomicInteger(10000000);

    @Autowired
    private KippsContactSyncStateStore stateStore;

    @Autowired
    private LeadService leadService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Value("${leadflow.institution.id}")
    private String institutionId;

    private String leadId;

    @AfterEach
    void cleanUp() {
        if (leadId != null) {
            jdbcTemplate.update("""
                    DELETE FROM contact_sync_state
                    WHERE institution_id = ?
                      AND lead_id = ?
                    """,
                    institutionId,
                    leadId
            );

            jdbcTemplate.update("""
                    DELETE FROM lead_record
                    WHERE institution_id = ?
                      AND id = ?
                    """,
                    institutionId,
                    leadId
            );
        }
    }

    @Test
    void createsPendingRecordAndRepeatedSchedulingDoesNotDuplicate()
            throws Exception {

        createLead();

        assertTrue(stateStore.markPending(institutionId, leadId));
        assertTrue(stateStore.markPending(institutionId, leadId));

        assertEquals(1, stateCount());

        var state = stateStore.find(institutionId, leadId)
                .orElseThrow();

        assertEquals("PENDING", state.syncStatus());
        assertNull(state.externalContactId());
        assertNull(state.lastErrorCode());
    }

    @Test
    void marksContactSyncedAndStoresExternalContactId()
            throws Exception {

        createLead();

        stateStore.markPending(institutionId, leadId);

        String externalContactId = UUID.randomUUID().toString();

        stateStore.markSynced(
                institutionId,
                leadId,
                externalContactId
        );

        var state = stateStore.find(institutionId, leadId)
                .orElseThrow();

        assertEquals("SYNCED", state.syncStatus());
        assertEquals(externalContactId, state.externalContactId());
        assertNotNull(state.lastSyncedAt());
        assertNull(state.lastErrorCode());
    }

    @Test
    void marksFailedAndAllowsRetry()
            throws Exception {

        createLead();

        stateStore.markPending(institutionId, leadId);

        stateStore.markFailed(
                institutionId,
                leadId,
                "REMOTE_UNAVAILABLE"
        );

        var failedState = stateStore.find(institutionId, leadId)
                .orElseThrow();

        assertEquals("FAILED", failedState.syncStatus());
        assertEquals(
                "REMOTE_UNAVAILABLE",
                failedState.lastErrorCode()
        );

        assertTrue(stateStore.markPending(institutionId, leadId));

        var retryState = stateStore.find(institutionId, leadId)
                .orElseThrow();

        assertEquals("PENDING", retryState.syncStatus());
        assertNull(retryState.lastErrorCode());
    }

    @Test
    void disabledSynchronizationCannotBeScheduledAgain()
            throws Exception {

        createLead();

        stateStore.markPending(institutionId, leadId);
        stateStore.markDisabled(institutionId, leadId);

        assertFalse(
                stateStore.markPending(institutionId, leadId)
        );

        var state = stateStore.find(institutionId, leadId)
                .orElseThrow();

        assertEquals("DISABLED", state.syncStatus());
    }

    @Test
    void rejectsMarkingMissingSyncRecordAsSynced()
            throws Exception {

        createLead();

        assertThrows(
                IllegalStateException.class,
                () -> stateStore.markSynced(
                        institutionId,
                        leadId,
                        UUID.randomUUID().toString()
                )
        );
    }

    @Test
    void rejectsMissingExternalContactId()
            throws Exception {

        createLead();

        stateStore.markPending(institutionId, leadId);

        assertThrows(
                IllegalArgumentException.class,
                () -> stateStore.markSynced(
                        institutionId,
                        leadId,
                        " "
                )
        );
    }

        @Test
    void claimsAttemptOnlyOnceUntilLeaseExpires()
            throws Exception {

        createLead();

        assertTrue(stateStore.markPending(institutionId, leadId));

        // First worker successfully claims the attempt.
        assertTrue(stateStore.claimAttempt(institutionId, leadId));

        // Another worker must not claim during the active lease.
        assertFalse(stateStore.claimAttempt(institutionId, leadId));

        // Simulate the lease expiring.
        jdbcTemplate.update("""
                UPDATE contact_sync_state
                SET next_attempt_at = CURRENT_TIMESTAMP(6)
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = 'KIPPS'
                """,
                institutionId,
                leadId
        );

        // The record can now be claimed again.
        assertTrue(stateStore.claimAttempt(institutionId, leadId));

        Integer attempts = jdbcTemplate.queryForObject("""
                SELECT attempt_count
                FROM contact_sync_state
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = 'KIPPS'
                """,
                Integer.class,
                institutionId,
                leadId
        );

        assertEquals(2, attempts);
    }

    @Test
    void retryableFailureIsScheduledAndBecomesEligibleWhenDue()
            throws Exception {

        createLead();

        assertTrue(stateStore.markPending(institutionId, leadId));
        assertTrue(stateStore.claimAttempt(institutionId, leadId));

        stateStore.markFailed(
                institutionId,
                leadId,
                "REMOTE_UNAVAILABLE",
                true
        );

        Integer retryScheduled = jdbcTemplate.queryForObject("""
                SELECT CASE
                    WHEN next_attempt_at > CURRENT_TIMESTAMP(6)
                    THEN 1 ELSE 0
                END
                FROM contact_sync_state
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = 'KIPPS'
                """,
                Integer.class,
                institutionId,
                leadId
        );

        assertEquals(1, retryScheduled);

        // The retry must not run before its scheduled time.
        assertFalse(
                stateStore.findDueLeadIds(institutionId, 20)
                        .contains(leadId)
        );

        // Simulate the backoff period having elapsed.
        jdbcTemplate.update("""
                UPDATE contact_sync_state
                SET next_attempt_at = CURRENT_TIMESTAMP(6)
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = 'KIPPS'
                """,
                institutionId,
                leadId
        );

        assertTrue(
                stateStore.findDueLeadIds(institutionId, 20)
                        .contains(leadId)
        );

        assertTrue(stateStore.claimAttempt(institutionId, leadId));
    }

    @Test
    void permanentFailureIsNotScheduledForRetry()
            throws Exception {

        createLead();

        assertTrue(stateStore.markPending(institutionId, leadId));
        assertTrue(stateStore.claimAttempt(institutionId, leadId));

        stateStore.markFailed(
                institutionId,
                leadId,
                "KIPPS_HTTP_401",
                false
        );

        var state = stateStore.find(institutionId, leadId)
                .orElseThrow();

        assertEquals("FAILED", state.syncStatus());
        assertEquals("KIPPS_HTTP_401", state.lastErrorCode());

        Integer nextAttemptIsNull = jdbcTemplate.queryForObject("""
                SELECT CASE
                    WHEN next_attempt_at IS NULL
                    THEN 1 ELSE 0
                END
                FROM contact_sync_state
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = 'KIPPS'
                """,
                Integer.class,
                institutionId,
                leadId
        );

        assertEquals(1, nextAttemptIsNull);

        assertFalse(
                stateStore.findDueLeadIds(institutionId, 20)
                        .contains(leadId)
        );
    }

    @Test
    void doesNotClaimOrReturnRecordsThatExhaustedMaximumAttempts()
            throws Exception {

        createLead();

        assertTrue(stateStore.markPending(institutionId, leadId));

        // Simulate five already-consumed attempts.
        jdbcTemplate.update("""
                UPDATE contact_sync_state
                SET attempt_count = 5,
                    next_attempt_at = CURRENT_TIMESTAMP(6)
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = 'KIPPS'
                """,
                institutionId,
                leadId
        );

        assertFalse(stateStore.claimAttempt(institutionId, leadId));

        assertFalse(
                stateStore.findDueLeadIds(institutionId, 20)
                        .contains(leadId)
        );
    }

    private void createLead() throws Exception {

        String phoneNumber = "+9198"
                + String.format(
                        "%08d",
                        PHONE_SEQUENCE.incrementAndGet()
                );

        Lead lead = leadService.createLead(
                institutionId,
                new LeadCreationCommand(
                        phoneNumber,
                        "Sync Test",
                        null,
                        null,
                        "English",
                        "WHATSAPP"
                )
        );

        leadId = lead.getId();
    }

    private int stateCount() {

        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM contact_sync_state
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = 'KIPPS'
                """,
                Integer.class,
                institutionId,
                leadId
        );

        return count == null ? 0 : count;
    }
}