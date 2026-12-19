
package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.integration.messaging.InboundMessage;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class KippsInboundMessageProcessorTest {

    private static final String INSTITUTION_ID =
            "11111111-1111-4111-8111-111111111111";

    @Autowired
    private KippsInboundMessageProcessor processor;

    @Autowired
    private KippsInboundEventStore eventStore;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<String> eventIds = new ArrayList<>();
    private final List<String> testPhones = new ArrayList<>();
    private final KippsContactSyncService contactSyncService =
        org.mockito.Mockito.mock(KippsContactSyncService.class);

    @AfterEach
    void cleanup() {

        for (String phone : testPhones) {

            List<String> leadIds = jdbcTemplate.query(
                    """
                    SELECT id
                    FROM lead_record
                    WHERE institution_id = ?
                      AND phone_e164 = ?
                    """,
                    (rs, rowNum) -> rs.getString("id"),
                    INSTITUTION_ID,
                    phone
            );

            for (String leadId : leadIds) {

                jdbcTemplate.update(
                        """
                        DELETE FROM message
                        WHERE institution_id = ?
                          AND lead_id = ?
                        """,
                        INSTITUTION_ID,
                        leadId
                );

                jdbcTemplate.update(
                        """
                        DELETE FROM conversation
                        WHERE institution_id = ?
                          AND lead_id = ?
                        """,
                        INSTITUTION_ID,
                        leadId
                );

                jdbcTemplate.update(
        """
        DELETE FROM contact_sync_state
        WHERE institution_id = ?
          AND lead_id = ?
          AND provider = 'KIPPS'
        """,
        INSTITUTION_ID,
        leadId
);

                jdbcTemplate.update(
                        """
                        DELETE FROM lead_record
                        WHERE institution_id = ?
                          AND id = ?
                        """,
                        INSTITUTION_ID,
                        leadId
                );
            }
        }

        for (String eventId : eventIds) {
            jdbcTemplate.update(
                    """
                    DELETE FROM integration_event
                    WHERE institution_id = ?
                      AND id = ?
                    """,
                    INSTITUTION_ID,
                    eventId
            );
        }
    }

    @Test
    void savesLeadConversationMessageAndCompletesEvent() {

        String phone = generateTestPhone();
        testPhones.add(phone);

        InboundMessage inbound = createMessage(
                "message-" + UUID.randomUUID(),
                "conversation-" + UUID.randomUUID(),
                phone,
                "Test Student",
                "I am interested in Java Spring Boot.",
                null
        );

        String eventId = enqueue(inbound);

        worker().processNextEvent();

        assertEventStatus(eventId, "PROCESSED");

        String leadId = jdbcTemplate.queryForObject(
                """
                SELECT id
                FROM lead_record
                WHERE institution_id = ?
                  AND phone_e164 = ?
                """,
                String.class,
                INSTITUTION_ID,
                phone
        );

        assertNotNull(leadId);

        assertEquals(
                1,
                count(
                        """
                        SELECT COUNT(*)
                        FROM conversation
                        WHERE institution_id = ?
                          AND lead_id = ?
                          AND provider = 'KIPPS'
                        """,
                        INSTITUTION_ID,
                        leadId
                )
        );

        assertEquals(
                1,
                count(
                        """
                        SELECT COUNT(*)
                        FROM message
                        WHERE institution_id = ?
                          AND lead_id = ?
                          AND direction = 'INBOUND'
                        """,
                        INSTITUTION_ID,
                        leadId
                )
        );

        assertEquals(
                "I am interested in Java Spring Boot.",
                jdbcTemplate.queryForObject(
                        """
                        SELECT body_text
                        FROM message
                        WHERE institution_id = ?
                          AND lead_id = ?
                        """,
                        String.class,
                        INSTITUTION_ID,
                        leadId
                )
        );
    }

    @Test
void contactSyncFailureDoesNotFailSavedInboundEvent() {

    String phone = generateTestPhone();
    testPhones.add(phone);

    InboundMessage inbound = createMessage(
            "sync-failure-" + UUID.randomUUID(),
            "sync-failure-conversation-" + UUID.randomUUID(),
            phone,
            "Sync Failure Student",
            "I am interested in Java Full Stack.",
            null
    );

    String eventId = enqueue(inbound);

    // Simulate Kipps Contacts being unavailable.
    org.mockito.Mockito.when(
            contactSyncService.syncLead(
                    org.mockito.ArgumentMatchers.eq(INSTITUTION_ID),
                    org.mockito.ArgumentMatchers.anyString()
            )
    ).thenAnswer(invocation -> {
        throw new IllegalStateException(
                "Simulated Kipps Contacts outage"
        );
    });

    // The worker should save the inbound event first,
    // then handle the contact-sync failure independently.
    worker().processNextEvent();

    // SAVE must remain successful.
    assertEventStatus(eventId, "PROCESSED");

    String leadId = jdbcTemplate.queryForObject(
            """
            SELECT id
            FROM lead_record
            WHERE institution_id = ?
              AND phone_e164 = ?
            """,
            String.class,
            INSTITUTION_ID,
            phone
    );

    assertNotNull(leadId);

    // The inbound message must remain saved.
    assertEquals(
            1,
            count(
                    """
                    SELECT COUNT(*)
                    FROM message
                    WHERE institution_id = ?
                      AND lead_id = ?
                      AND direction = 'INBOUND'
                      AND provider = 'KIPPS'
                    """,
                    INSTITUTION_ID,
                    leadId
            )
    );

    // The sync intent must remain available for retry.
    assertEquals(
            "PENDING",
            jdbcTemplate.queryForObject(
                    """
                    SELECT sync_status
                    FROM contact_sync_state
                    WHERE institution_id = ?
                      AND lead_id = ?
                      AND provider = 'KIPPS'
                    """,
                    String.class,
                    INSTITUTION_ID,
                    leadId
            )
    );

    org.mockito.Mockito.verify(contactSyncService)
            .syncLead(INSTITUTION_ID, leadId);
}

    @Test
    void repeatedProviderEventDoesNotCreateDuplicateMessages() {

        String phone = generateTestPhone();
        testPhones.add(phone);

        InboundMessage inbound = createMessage(
                "duplicate-" + UUID.randomUUID(),
                "conversation-" + UUID.randomUUID(),
                phone,
                "Test Student",
                "Hello admissions team.",
                null
        );

        String firstEventId = enqueue(inbound);
        String duplicateEventId = enqueue(inbound);

        assertEquals(firstEventId, duplicateEventId);

        worker().processNextEvent();
        worker().processNextEvent();

        assertEventStatus(firstEventId, "PROCESSED");

        assertEquals(
                1,
                count(
                        """
                        SELECT COUNT(*)
                        FROM lead_record
                        WHERE institution_id = ?
                          AND phone_e164 = ?
                        """,
                        INSTITUTION_ID,
                        phone
                )
        );

        assertEquals(
                1,
                count(
                        """
                        SELECT COUNT(*)
                        FROM message m
                        JOIN lead_record l
                          ON l.id = m.lead_id
                         AND l.institution_id = m.institution_id
                        WHERE l.institution_id = ?
                          AND l.phone_e164 = ?
                        """,
                        INSTITUTION_ID,
                        phone
                )
        );
    }

    @Test
    void missingSenderPhoneFailsWithoutCreatingLead() {

        int leadsBefore = count(
                """
                SELECT COUNT(*)
                FROM lead_record
                WHERE institution_id = ?
                """,
                INSTITUTION_ID
        );

        InboundMessage inbound = createMessage(
                "missing-phone-" + UUID.randomUUID(),
                "conversation-" + UUID.randomUUID(),
                null,
                "Test Student",
                "Please share course details.",
                null
        );

        String eventId = enqueue(inbound);

        worker().processNextEvent();

        assertEventStatus(eventId, "FAILED");

        assertEquals(
                "SENDER_IDENTITY_MISSING",
                jdbcTemplate.queryForObject(
                        """
                        SELECT last_error_code
                        FROM integration_event
                        WHERE id = ?
                        """,
                        String.class,
                        eventId
                )
        );

        int leadsAfter = count(
                """
                SELECT COUNT(*)
                FROM lead_record
                WHERE institution_id = ?
                """,
                INSTITUTION_ID
        );

        assertEquals(leadsBefore, leadsAfter);
    }

    @Test
    void messageInsertFailureRollsBackLeadAndConversation() {

        String phone = generateTestPhone();
        testPhones.add(phone);

        String externalConversationId =
                "rollback-conversation-" + UUID.randomUUID();

        String externalMessageId =
                "rollback-message-" + UUID.randomUUID();

        InboundMessage inbound = createMessage(
                externalMessageId,
                externalConversationId,
                phone,
                "Rollback Test",
                "This message should not be saved.",
                "M".repeat(501)
        );

        String eventId = enqueue(inbound);

        // The media_reference column allows at most 500 characters.
        // Its insert should fail after lead and conversation creation.
        worker().processNextEvent();

        assertEventStatus(eventId, "FAILED");

        assertEquals(
                "PROCESSING_ERROR",
                jdbcTemplate.queryForObject(
                        """
                        SELECT last_error_code
                        FROM integration_event
                        WHERE id = ?
                        """,
                        String.class,
                        eventId
                )
        );

        assertEquals(
                0,
                count(
                        """
                        SELECT COUNT(*)
                        FROM lead_record
                        WHERE institution_id = ?
                          AND phone_e164 = ?
                        """,
                        INSTITUTION_ID,
                        phone
                )
        );

        assertEquals(
                0,
                count(
                        """
                        SELECT COUNT(*)
                        FROM conversation
                        WHERE institution_id = ?
                          AND external_conversation_id = ?
                        """,
                        INSTITUTION_ID,
                        externalConversationId
                )
        );

        assertEquals(
                0,
                count(
                        """
                        SELECT COUNT(*)
                        FROM message
                        WHERE institution_id = ?
                          AND provider_message_id = ?
                        """,
                        INSTITUTION_ID,
                        externalMessageId
                )
        );
    }

private KippsInboundEventWorker worker() {
    return new KippsInboundEventWorker(
            eventStore,
            processor,
            contactSyncService,
            INSTITUTION_ID,
            0
    );
}

    private String enqueue(InboundMessage inbound) {

        String eventId = eventStore.enqueue(
                INSTITUTION_ID,
                inbound
        );

        eventIds.add(eventId);

        return eventId;
    }

    private void assertEventStatus(
            String eventId,
            String expectedStatus
    ) {

        String actualStatus = jdbcTemplate.queryForObject(
                """
                SELECT processing_status
                FROM integration_event
                WHERE id = ?
                """,
                String.class,
                eventId
        );

        assertEquals(expectedStatus, actualStatus);
    }

    private int count(String sql, Object... arguments) {

        Integer result = jdbcTemplate.queryForObject(
                sql,
                Integer.class,
                arguments
        );

        return result == null ? 0 : result;
    }

    private String generateTestPhone() {

        return "+9198765" + String.format(
                "%05d",
                ThreadLocalRandom.current().nextInt(100000)
        );
    }

    private InboundMessage createMessage(
            String externalMessageId,
            String externalConversationId,
            String phone,
            String displayName,
            String bodyText,
            String mediaReference
    ) {

        return new InboundMessage(
                "KIPPS",
                externalMessageId,
                externalConversationId,
                phone,
                displayName,
                "TEXT",
                bodyText,
                mediaReference,
                null,
                Instant.parse("2026-12-19T12:00:00Z")
        );
    }
}
