
package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.integration.messaging.InboundMessage;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "leadflow.integrations.kipps.worker.enabled=false"
})
@ActiveProfiles("local")
class KippsInboundMessageProcessorMySqlTest {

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
    void savesLeadConversationAndMessageInMySql() {

        String phone = generateTestPhone();
        testPhones.add(phone);

        InboundMessage inbound = createMessage(
                "mysql-message-" + UUID.randomUUID(),
                "mysql-conversation-" + UUID.randomUUID(),
                phone,
                "MySQL Test Student",
                "I am interested in Java Spring Boot.",
                null
        );

        String eventId = enqueue(inbound);

        RuntimeException failure = processSpecificEvent(eventId);

        assertNull(failure, "SAVE processing should succeed.");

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
                          AND channel = 'WHATSAPP'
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
                          AND provider = 'KIPPS'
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
    void duplicateProviderEventCreatesOnlyOneMessageInMySql() {

        String phone = generateTestPhone();
        testPhones.add(phone);

        InboundMessage inbound = createMessage(
                "mysql-duplicate-" + UUID.randomUUID(),
                "mysql-conversation-" + UUID.randomUUID(),
                phone,
                "Duplicate Test Student",
                "Hello admissions team.",
                null
        );

        String firstId = enqueue(inbound);
        String duplicateId = enqueue(inbound);

        assertEquals(firstId, duplicateId);

        RuntimeException failure = processSpecificEvent(firstId);

        assertNull(failure);

        assertEventStatus(firstId, "PROCESSED");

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
    void missingSenderPhoneDoesNotCreateLeadInMySql() {

        int leadsBefore = count(
                """
                SELECT COUNT(*)
                FROM lead_record
                WHERE institution_id = ?
                """,
                INSTITUTION_ID
        );

        InboundMessage inbound = createMessage(
                "mysql-missing-phone-" + UUID.randomUUID(),
                "mysql-conversation-" + UUID.randomUUID(),
                null,
                "Unknown Student",
                "Please share course details.",
                null
        );

        String eventId = enqueue(inbound);

        RuntimeException failure = processSpecificEvent(eventId);

        assertInstanceOf(
                KippsInboundMessageProcessor.MissingSenderIdentityException.class,
                failure
        );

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
    void failedMessageInsertRollsBackLeadAndConversationInMySql() {

        String phone = generateTestPhone();
        testPhones.add(phone);

        String externalConversationId =
                "mysql-rollback-conversation-" + UUID.randomUUID();

        String externalMessageId =
                "mysql-rollback-message-" + UUID.randomUUID();

        InboundMessage inbound = createMessage(
                externalMessageId,
                externalConversationId,
                phone,
                "Rollback Test Student",
                "This message must not be saved.",
                "M".repeat(501)
        );

        String eventId = enqueue(inbound);

        RuntimeException failure = processSpecificEvent(eventId);

        assertInstanceOf(
                DataIntegrityViolationException.class,
                failure
        );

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

    /**
     * Claims exactly the event created by this test.
     * This avoids consuming unrelated pending production events.
     */
    private RuntimeException processSpecificEvent(String eventId) {

        String payloadJson = jdbcTemplate.queryForObject(
                """
                SELECT sanitized_payload
                FROM integration_event
                WHERE institution_id = ?
                  AND id = ?
                  AND processing_status = 'RECEIVED'
                """,
                String.class,
                INSTITUTION_ID,
                eventId
        );

        assertNotNull(payloadJson);

        int updated = jdbcTemplate.update(
                """
                UPDATE integration_event
                SET processing_status = 'PROCESSING',
                    attempt_count = attempt_count + 1,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE institution_id = ?
                  AND id = ?
                  AND processing_status = 'RECEIVED'
                """,
                INSTITUTION_ID,
                eventId
        );

        assertEquals(1, updated);

        var claimedEvent =
                new KippsInboundEventStore.QueuedInboundEvent(
                        eventId,
                        payloadJson
                );

        try {
            processor.process(claimedEvent);
            return null;

        } catch (
                KippsInboundMessageProcessor.MissingSenderIdentityException
                exception
        ) {

            eventStore.markFailed(
                    eventId,
                    "SENDER_IDENTITY_MISSING"
            );

            return exception;

        } catch (RuntimeException exception) {

            eventStore.markFailed(
                    eventId,
                    "PROCESSING_ERROR"
            );

            return exception;
        }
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

        String status = jdbcTemplate.queryForObject(
                """
                SELECT processing_status
                FROM integration_event
                WHERE id = ?
                """,
                String.class,
                eventId
        );

        assertEquals(expectedStatus, status);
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
