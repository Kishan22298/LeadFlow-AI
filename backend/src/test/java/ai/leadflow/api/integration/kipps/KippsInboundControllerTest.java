package ai.leadflow.api.integration.kipps;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "leadflow.integrations.kipps.api-key=controller-test-secret",
        "leadflow.integrations.kipps.worker.enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class KippsInboundControllerTest {

    private static final String ENDPOINT =
            "/api/v1/integrations/kipps/inbound";

    private static final String API_KEY = "controller-test-secret";

    private static final String TEST_EVENT_PREFIX = "controller-test-";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JsonMapper jsonMapper;

    @Value("${leadflow.institution.id}")
    private String institutionId;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("""
                DELETE FROM integration_event
                WHERE institution_id = ?
                  AND provider = 'KIPPS'
                  AND idempotency_key LIKE 'controller-test-%'
                """,
                institutionId
        );
    }

    @Test
    void rejectsRequestWhenApiKeyIsMissing() throws Exception {

        String eventId = newEventId();

        mockMvc.perform(
                post(ENDPOINT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload("Hello", eventId))
        )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value("error"));

        assertEquals(0, eventCount(eventId));
    }

    @Test
    void rejectsRequestWhenApiKeyIsInvalid() throws Exception {

        String eventId = newEventId();

        mockMvc.perform(
                post(ENDPOINT)
                        .header("X-LeadFlow-API-Key", "wrong-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload("Hello", eventId))
        )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value("error"));

        assertEquals(0, eventCount(eventId));
    }

    @Test
    void rejectsNonObjectJsonPayload() throws Exception {

        mockMvc.perform(
                post(ENDPOINT)
                        .header("X-LeadFlow-API-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[]")
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("error"));
    }

    @Test
    void acceptsValidInboundMessageAndPersistsEvent() throws Exception {

        String eventId = newEventId();
        String message = "Interested in Java Spring Boot course";

        mockMvc.perform(
                post(ENDPOINT)
                        .header("X-LeadFlow-API-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload(message, eventId))
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("accepted"))
                .andExpect(jsonPath("$.reply").isNotEmpty())
                .andExpect(jsonPath("$.requestId").isNotEmpty());

        assertEquals(1, eventCount(eventId));

        String processingStatus = jdbcTemplate.queryForObject("""
                SELECT processing_status
                FROM integration_event
                WHERE institution_id = ?
                  AND provider = 'KIPPS'
                  AND idempotency_key = ?
                """,
                String.class,
                institutionId,
                eventId
        );

        assertEquals("RECEIVED", processingStatus);

        String persistedPayload = jdbcTemplate.queryForObject("""
                SELECT sanitized_payload
                FROM integration_event
                WHERE institution_id = ?
                  AND provider = 'KIPPS'
                  AND idempotency_key = ?
                """,
                String.class,
                institutionId,
                eventId
        );

        JsonNode savedMessage = jsonMapper.readTree(persistedPayload);

        assertEquals("KIPPS", savedMessage.get("provider").asText());
        assertEquals(eventId, savedMessage.get("externalMessageId").asText());
        assertEquals(message, savedMessage.get("bodyText").asText());
        assertEquals(
                "+919876543210",
                savedMessage.get("senderPhone").asText()
        );
    }

    @Test
    void duplicateProviderEventDoesNotCreateAnotherEvent() throws Exception {

        String eventId = newEventId();

        mockMvc.perform(
                post(ENDPOINT)
                        .header("X-LeadFlow-API-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload("First message", eventId))
        )
                .andExpect(status().isOk());

        mockMvc.perform(
                post(ENDPOINT)
                        .header("X-LeadFlow-API-Key", API_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload("Second message", eventId))
        )
                .andExpect(status().isOk());

        assertEquals(1, eventCount(eventId));

        String persistedPayload = jdbcTemplate.queryForObject("""
                SELECT sanitized_payload
                FROM integration_event
                WHERE institution_id = ?
                  AND provider = 'KIPPS'
                  AND idempotency_key = ?
                """,
                String.class,
                institutionId,
                eventId
        );

        JsonNode savedMessage = jsonMapper.readTree(persistedPayload);

        assertEquals("First message", savedMessage.get("bodyText").asText());
    }

    private String newEventId() {
        return TEST_EVENT_PREFIX + UUID.randomUUID();
    }

    private String payload(String message, String eventId) {
        return """
                {
                    "message": "%s",
                    "eventId": "%s",
                    "sender_phone": "+919876543210"
                }
                """.formatted(message, eventId);
    }

    private int eventCount(String eventId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                FROM integration_event
                WHERE institution_id = ?
                  AND provider = 'KIPPS'
                  AND idempotency_key = ?
                """,
                Integer.class,
                institutionId,
                eventId
        );

        return count == null ? 0 : count;
    }
}