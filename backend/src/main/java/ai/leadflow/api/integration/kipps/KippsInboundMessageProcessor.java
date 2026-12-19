
package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.lead.Lead;
import ai.leadflow.api.lead.LeadCreationCommand;
import ai.leadflow.api.lead.LeadService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class KippsInboundMessageProcessor {

    private static final String PROVIDER = "KIPPS";

    private static final Set<String> MESSAGE_TYPES = Set.of(
            "TEXT",
            "IMAGE",
            "DOCUMENT",
            "AUDIO",
            "VIDEO",
            "LOCATION",
            "OTHER"
    );

    private final ObjectMapper objectMapper;
    private final JdbcTemplate jdbcTemplate;
    private final LeadService leadService;
    private final KippsInboundEventStore eventStore;
    private final String institutionId;
    private final KippsContactSyncStateStore contactSyncStateStore;

    public KippsInboundMessageProcessor(
            ObjectMapper objectMapper,
            JdbcTemplate jdbcTemplate,
            LeadService leadService,
            KippsInboundEventStore eventStore,
            KippsContactSyncStateStore contactSyncStateStore,
            @Value("${leadflow.institution.id}") String institutionId
    ) {
        this.objectMapper = objectMapper;
        this.jdbcTemplate = jdbcTemplate;
        this.leadService = leadService;
        this.eventStore = eventStore;
        this.institutionId = institutionId;
        this.contactSyncStateStore = contactSyncStateStore;
    }

    /**
     * Processes one claimed Kipps event.
     *
     * Lead creation, conversation creation, message insertion,
     * and event completion participate in the same transaction.
     */
    @Transactional
    public String process(
            KippsInboundEventStore.QueuedInboundEvent event
    ) {

        if (event == null
                || event.payloadJson() == null
                || event.payloadJson().isBlank()) {

            throw new IllegalArgumentException(
                    "Queued inbound event payload is required."
            );
        }

        JsonNode payload = objectMapper.readTree(
                event.payloadJson()
        );

        String provider = requiredText(payload, "provider");

        if (!PROVIDER.equals(provider)) {
            throw new IllegalArgumentException(
                    "Unsupported inbound message provider."
            );
        }

        String senderPhone = optionalText(
                payload,
                "senderPhone"
        );

        if (senderPhone == null) {
            throw new MissingSenderIdentityException();
        }

        String bodyText = requiredText(
                payload,
                "bodyText"
        );

        String displayName = optionalText(
                payload,
                "senderDisplayName"
        );

        String firstName = displayName != null
                ? displayName
                : "WhatsApp Lead";

        String externalMessageId = optionalText(
                payload,
                "externalMessageId"
        );

        String externalConversationId = optionalText(
                payload,
                "externalConversationId"
        );

        String messageType = resolveMessageType(
                optionalText(payload, "messageType")
        );

        String mediaReference = optionalText(
                payload,
                "mediaReference"
        );

        String mediaMimeType = optionalText(
                payload,
                "mediaMimeType"
        );

        /*
         * Use the existing lead domain service.
         * Phone normalization and duplicate-phone handling
         * remain centralized in LeadService.
         */
        Lead lead = leadService.createLead(
                institutionId,
                new LeadCreationCommand(
                        senderPhone,
                        firstName,
                        null,
                        null,
                        null,
                        "WHATSAPP"
                )
        );
        // Persist the contact-sync intent in the same SAVE transaction.
// Restricted leads must not be queued for external contact sync.
if ("ACTIVE".equalsIgnoreCase(lead.getRetentionStatus())) {
    contactSyncStateStore.markPending(
            institutionId,
            lead.getId()
    );
}

        /*
         * Use provider occurrence time when supplied.
         * Otherwise use the event's original database receipt time.
         */
        Timestamp receivedAt = jdbcTemplate.queryForObject(
                """
                SELECT received_at
                FROM integration_event
                WHERE id = ?
                  AND institution_id = ?
                  AND provider = ?
                  AND processing_status = 'PROCESSING'
                """,
                Timestamp.class,
                event.id(),
                institutionId,
                PROVIDER
        );

        if (receivedAt == null) {
            throw new IllegalStateException(
                    "Inbound event receipt timestamp was not found."
            );
        }

        String occurredAtText = optionalText(
                payload,
                "occurredAt"
        );

        Instant occurredAt = occurredAtText == null
                ? receivedAt.toInstant()
                : Instant.parse(occurredAtText);

        Timestamp messageTimestamp =
                Timestamp.from(occurredAt);

        /*
         * Resolve the existing conversation or create one.
         */
        String conversationId = findOrCreateConversation(
                lead.getId(),
                externalConversationId,
                messageTimestamp
        );

        /*
         * Persist the inbound message.
         */
        String messageId = UUID.randomUUID().toString();

        jdbcTemplate.update("""
                INSERT INTO message (
                    id,
                    institution_id,
                    conversation_id,
                    lead_id,
                    direction,
                    provider,
                    provider_message_id,
                    message_type,
                    body_text,
                    media_reference,
                    media_mime_type,
                    delivery_status,
                    occurred_at,
                    created_at
                )
                VALUES (
                    ?, ?, ?, ?,
                    'INBOUND',
                    'KIPPS',
                    ?, ?, ?, ?, ?,
                    'RECEIVED',
                    ?,
                    CURRENT_TIMESTAMP(6)
                )
                """,
                messageId,
                institutionId,
                conversationId,
                lead.getId(),
                externalMessageId,
                messageType,
                bodyText,
                mediaReference,
                mediaMimeType,
                messageTimestamp
        );

        jdbcTemplate.update("""
                UPDATE conversation
                SET last_message_at = CASE
                        WHEN last_message_at IS NULL
                             OR last_message_at < ?
                        THEN ?
                        ELSE last_message_at
                    END,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE institution_id = ?
                  AND id = ?
                """,
                messageTimestamp,
                messageTimestamp,
                institutionId,
                conversationId
        );

        /*
         * This joins the current transaction.
         * If any earlier database operation fails, the lead,
         * conversation, message and event-status update roll back.
         */
        eventStore.markProcessed(event.id());
        return lead.getId();
    }

    private String findOrCreateConversation(
            String leadId,
            String externalConversationId,
            Timestamp occurredAt
    ) {

        if (externalConversationId != null) {

            List<ConversationReference> matches =
                    jdbcTemplate.query(
                            """
                            SELECT id, lead_id
                            FROM conversation
                            WHERE institution_id = ?
                              AND provider = ?
                              AND external_conversation_id = ?
                            """,
                            (rs, rowNum) ->
                                    new ConversationReference(
                                            rs.getString("id"),
                                            rs.getString("lead_id")
                                    ),
                            institutionId,
                            PROVIDER,
                            externalConversationId
                    );

            if (!matches.isEmpty()) {

                ConversationReference existing =
                        matches.get(0);

                if (!leadId.equals(existing.leadId())) {
                    throw new IllegalStateException(
                            "External conversation is linked to another lead."
                    );
                }

                return existing.id();
            }
        } else {

            /*
             * Without a provider conversation ID, reuse the
             * latest open WhatsApp conversation for this lead.
             */
            List<String> existing = jdbcTemplate.query(
                    """
                    SELECT id
                    FROM conversation
                    WHERE institution_id = ?
                      AND lead_id = ?
                      AND provider = ?
                      AND channel = 'WHATSAPP'
                      AND status = 'OPEN'
                    ORDER BY started_at DESC
                    LIMIT 1
                    """,
                    (rs, rowNum) -> rs.getString("id"),
                    institutionId,
                    leadId,
                    PROVIDER
            );

            if (!existing.isEmpty()) {
                return existing.get(0);
            }
        }

        String conversationId = UUID.randomUUID().toString();

        jdbcTemplate.update("""
                INSERT INTO conversation (
                    id,
                    institution_id,
                    lead_id,
                    channel,
                    provider,
                    external_conversation_id,
                    status,
                    owner_type,
                    started_at,
                    last_message_at,
                    created_at,
                    updated_at
                )
                VALUES (
                    ?, ?, ?,
                    'WHATSAPP',
                    'KIPPS',
                    ?,
                    'OPEN',
                    'AI',
                    ?,
                    ?,
                    CURRENT_TIMESTAMP(6),
                    CURRENT_TIMESTAMP(6)
                )
                """,
                conversationId,
                institutionId,
                leadId,
                externalConversationId,
                occurredAt,
                occurredAt
        );

        return conversationId;
    }

    private String requiredText(
            JsonNode payload,
            String field
    ) {

        String value = optionalText(payload, field);

        if (value == null) {
            throw new IllegalArgumentException(
                    "Required inbound field is missing: " + field
            );
        }

        return value;
    }

    private String optionalText(
            JsonNode payload,
            String field
    ) {

        JsonNode value = payload.get(field);

        if (value == null || value.isNull()) {
            return null;
        }

        if (!value.isTextual()) {
            throw new IllegalArgumentException(
                    "Inbound field must be text: " + field
            );
        }

        String text = value.asText().trim();

        return text.isBlank() ? null : text;
    }

    private String resolveMessageType(String value) {

        if (value == null) {
            return "TEXT";
        }

        String normalized = value.toUpperCase();

        return MESSAGE_TYPES.contains(normalized)
                ? normalized
                : "OTHER";
    }

    private record ConversationReference(
            String id,
            String leadId
    ) {
    }

    public static final class MissingSenderIdentityException
            extends RuntimeException {

        public MissingSenderIdentityException() {
            super(
                    "SENDER_IDENTITY_MISSING: "
                    + "Kipps did not supply the sender phone number."
            );
        }
    }
}
