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

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "leadflow.integrations.kipps.worker.enabled=false",
        "leadflow.integrations.kipps.contact-sync-recovery.enabled=false"
})
@ActiveProfiles("local")
class KippsContactSyncStateStoreMySqlTest {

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
    void cleanup() {

        if (leadId == null) {
            return;
        }

        jdbcTemplate.update("""
                DELETE FROM contact_sync_state
                WHERE institution_id = ?
                  AND lead_id = ?
                  AND provider = 'KIPPS'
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

    @Test
    void mysqlAllowsOnlyOneConcurrentAttemptClaim()
            throws Exception {

        createLead();

        assertTrue(stateStore.markPending(institutionId, leadId));

        ExecutorService executor = Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {

            Future<Boolean> first = executor.submit(() -> {
                ready.countDown();

                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Timed out waiting for concurrent claim test."
                    );
                }

                return stateStore.claimAttempt(institutionId, leadId);
            });

            Future<Boolean> second = executor.submit(() -> {
                ready.countDown();

                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Timed out waiting for concurrent claim test."
                    );
                }

                return stateStore.claimAttempt(institutionId, leadId);
            });

            assertTrue(
                    ready.await(10, TimeUnit.SECONDS),
                    "Both workers should be ready."
            );

            start.countDown();

            boolean firstClaimed = first.get(15, TimeUnit.SECONDS);
            boolean secondClaimed = second.get(15, TimeUnit.SECONDS);

            int successfulClaims =
                    (firstClaimed ? 1 : 0)
                    + (secondClaimed ? 1 : 0);

            assertEquals(
                    1,
                    successfulClaims,
                    "Exactly one worker must claim the synchronization attempt."
            );

            assertEquals(1, attemptCount());

        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void mysqlRetryableFailureBecomesEligibleWhenBackoffExpires()
            throws Exception {

        createLead();

        assertTrue(stateStore.markPending(institutionId, leadId));
        assertTrue(stateStore.claimAttempt(institutionId, leadId));

        stateStore.markFailed(
                institutionId,
                leadId,
                "KIPPS_UNAVAILABLE",
                true
        );

        Integer scheduledInFuture = jdbcTemplate.queryForObject("""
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

        assertEquals(1, scheduledInFuture);

        assertFalse(
                stateStore.findDueLeadIds(institutionId, 20)
                        .contains(leadId)
        );

        // Simulate the retry backoff period having elapsed.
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

        List<String> dueLeadIds =
                stateStore.findDueLeadIds(institutionId, 20);

        assertTrue(dueLeadIds.contains(leadId));

        assertTrue(stateStore.claimAttempt(institutionId, leadId));
        assertEquals(2, attemptCount());
    }

    @Test
    void mysqlPermanentFailureIsExcludedFromRecovery()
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

        assertFalse(stateStore.claimAttempt(institutionId, leadId));
    }

    @Test
    void mysqlDoesNotClaimAnExhaustedRecord()
            throws Exception {

        createLead();

        assertTrue(stateStore.markPending(institutionId, leadId));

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

        assertEquals(5, attemptCount());
    }

    private void createLead() {

        String phone = "+9198765" + String.format(
                "%05d",
                ThreadLocalRandom.current().nextInt(100000)
        );

        Lead lead = leadService.createLead(
                institutionId,
                new LeadCreationCommand(
                        phone,
                        "MySQL Retry Test",
                        null,
                        null,
                        "English",
                        "WHATSAPP"
                )
        );

        leadId = lead.getId();
    }

    private int attemptCount() {

        Integer count = jdbcTemplate.queryForObject("""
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

        return count == null ? 0 : count;
    }
}
