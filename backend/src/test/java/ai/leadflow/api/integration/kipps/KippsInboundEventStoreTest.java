
package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.integration.messaging.InboundMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class KippsInboundEventStoreTest {

    private static final String INSTITUTION_ID =
            "test-institution-001";

    private JdbcTemplate jdbcTemplate;
    private KippsInboundEventStore eventStore;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {

        DriverManagerDataSource dataSource =
                new DriverManagerDataSource();

        dataSource.setDriverClassName("org.h2.Driver");
        dataSource.setUrl(
                "jdbc:h2:mem:kipps_event_store_"
                        + UUID.randomUUID()
                        + ";MODE=MySQL;DB_CLOSE_DELAY=-1"
        );
        dataSource.setUsername("sa");
        dataSource.setPassword("");

        jdbcTemplate = new JdbcTemplate(dataSource);
        objectMapper = new ObjectMapper();

        jdbcTemplate.execute("""
                CREATE TABLE integration_event (
                    id CHAR(36) NOT NULL PRIMARY KEY,
                    institution_id CHAR(36) NOT NULL,
                    provider VARCHAR(40) NOT NULL,
                    event_type VARCHAR(80) NOT NULL,
                    external_event_id VARCHAR(160),
                    idempotency_key VARCHAR(160) NOT NULL,
                    payload_sha256 CHAR(64),
                    sanitized_payload CLOB,
                    processing_status VARCHAR(20) NOT NULL
                        DEFAULT 'RECEIVED',
                    attempt_count INT NOT NULL DEFAULT 0,
                    received_at TIMESTAMP(6) NOT NULL
                        DEFAULT CURRENT_TIMESTAMP(6),
                    processed_at TIMESTAMP(6),
                    last_error_code VARCHAR(80),
                    created_at TIMESTAMP(6) NOT NULL
                        DEFAULT CURRENT_TIMESTAMP(6),
                    updated_at TIMESTAMP(6) NOT NULL
                        DEFAULT CURRENT_TIMESTAMP(6),

                    CONSTRAINT uq_test_event_idempotency
                        UNIQUE (
                            institution_id,
                            provider,
                            idempotency_key
                        )
                )
                """);

        eventStore = new KippsInboundEventStore(jdbcTemplate);
    }

    @Test
    void persistsNormalizedInboundMessageAsValidJson()
            throws Exception {

        InboundMessage inbound = createMessage(
                "event-001",
                "+919876543210",
                "Hi, \"Admissions\" team!\nI am interested."
        );

        String eventRecordId =
                eventStore.enqueue(INSTITUTION_ID, inbound);

        String payloadJson = jdbcTemplate.queryForObject(
                """
                SELECT sanitized_payload
                FROM integration_event
                WHERE id = ?
                """,
                String.class,
                eventRecordId
        );

        JsonNode json = objectMapper.readTree(payloadJson);

        assertEquals("KIPPS", json.get("provider").asText());
        assertEquals(
                "event-001",
                json.get("externalMessageId").asText()
        );
        assertEquals(
                "+919876543210",
                json.get("senderPhone").asText()
        );
        assertEquals(
                "Hi, \"Admissions\" team!\nI am interested.",
                json.get("bodyText").asText()
        );
        assertEquals("TEXT", json.get("messageType").asText());
        assertTrue(json.has("occurredAt"));

        assertEquals(
                "RECEIVED",
                jdbcTemplate.queryForObject(
                        """
                        SELECT processing_status
                        FROM integration_event
                        WHERE id = ?
                        """,
                        String.class,
                        eventRecordId
                )
        );
    }

    @Test
    void duplicateProviderEventIdReturnsExistingRecord() {

        InboundMessage first = createMessage(
                "event-duplicate-001",
                "+919876543210",
                "First message"
        );

        InboundMessage duplicate = createMessage(
                "event-duplicate-001",
                "+919876543210",
                "Changed retry payload"
        );

        String firstId =
                eventStore.enqueue(INSTITUTION_ID, first);

        String secondId =
                eventStore.enqueue(INSTITUTION_ID, duplicate);

        assertEquals(firstId, secondId);

        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM integration_event
                WHERE institution_id = ?
                  AND provider = 'KIPPS'
                  AND idempotency_key = ?
                """,
                Integer.class,
                INSTITUTION_ID,
                "event-duplicate-001"
        );

        assertEquals(1, count);

        String storedPayload = jdbcTemplate.queryForObject(
                """
                SELECT sanitized_payload
                FROM integration_event
                WHERE id = ?
                """,
                String.class,
                firstId
        );

        assertEquals(
                "First message",
                objectMapper.readTree(storedPayload)
                        .get("bodyText")
                        .asText()
        );
    }

    @Test
    void missingProviderEventIdCreatesIndependentRequestKeys() {

        InboundMessage inbound = createMessage(
                null,
                null,
                "Hello"
        );

        String firstId =
                eventStore.enqueue(INSTITUTION_ID, inbound);

        String secondId =
                eventStore.enqueue(INSTITUTION_ID, inbound);

        assertNotEquals(firstId, secondId);

        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM integration_event
                WHERE institution_id = ?
                  AND provider = 'KIPPS'
                """,
                Integer.class,
                INSTITUTION_ID
        );

        assertEquals(2, count);
    }

    @Test
    void rejectsInvalidInboundMessage() {

        assertThrows(
                IllegalArgumentException.class,
                () -> eventStore.enqueue(INSTITUTION_ID, null)
        );

        InboundMessage blankMessage = createMessage(
                "event-blank-001",
                null,
                "   "
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> eventStore.enqueue(
                        INSTITUTION_ID,
                        blankMessage
                )
        );
    }

    @Test
void claimedEventContainsPersistedJsonAndIncrementsAttemptCount()
        throws Exception {

    InboundMessage inbound = createMessage(
            "event-claim-001",
            "+919876543210",
            "Hello from the durable queue"
    );

    String eventId =
            eventStore.enqueue(INSTITUTION_ID, inbound);

    var claimed = eventStore.claimNext(INSTITUTION_ID);

    assertTrue(claimed.isPresent());
    assertEquals(eventId, claimed.get().id());

    JsonNode json = objectMapper.readTree(
            claimed.get().payloadJson()
    );

    assertEquals(
            "Hello from the durable queue",
            json.get("bodyText").asText()
    );

    assertEquals(
            "PROCESSING",
            jdbcTemplate.queryForObject(
                    "SELECT processing_status FROM integration_event WHERE id = ?",
                    String.class,
                    eventId
            )
    );

    assertEquals(
            1,
            jdbcTemplate.queryForObject(
                    "SELECT attempt_count FROM integration_event WHERE id = ?",
                    Integer.class,
                    eventId
            )
    );
}

    private InboundMessage createMessage(
            String eventId,
            String senderPhone,
            String bodyText
    ) {
        return new InboundMessage(
                "KIPPS",
                eventId,
                "conversation-001",
                senderPhone,
                "Test Student",
                "TEXT",
                bodyText,
                null,
                null,
                Instant.parse("2026-12-19T12:00:00Z")
        );
    }
}
