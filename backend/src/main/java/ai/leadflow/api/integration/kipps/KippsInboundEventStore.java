
package ai.leadflow.api.integration.kipps;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ai.leadflow.api.integration.messaging.InboundMessage;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class KippsInboundEventStore {

    private static final String PROVIDER = "KIPPS";

    private final JdbcTemplate jdbcTemplate;

    public KippsInboundEventStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Persist an inbound event before acknowledging the request.
     *
     * A stable provider event ID is used for deduplication.
     * When unavailable, a unique request key is generated.
     */

    @Transactional
public String enqueue(
        String institutionId,
        InboundMessage inbound
) {
    if (inbound == null
            || !"KIPPS".equals(inbound.provider())
            || inbound.bodyText() == null
            || inbound.bodyText().isBlank()) {
        throw new IllegalArgumentException(
                "A valid Kipps inbound message is required."
        );
    }

    String providerEventId = inbound.externalMessageId();

    String idempotencyKey = providerEventId != null
            ? providerEventId
            : "request:" + UUID.randomUUID();

    // Store only normalized, allow-listed fields.
    String payloadJson = toSanitizedJson(inbound);

    String payloadHash = sha256(payloadJson);
    String recordId = UUID.randomUUID().toString();

    jdbcTemplate.update("""
            INSERT INTO integration_event (
                id,
                institution_id,
                provider,
                event_type,
                external_event_id,
                idempotency_key,
                payload_sha256,
                sanitized_payload,
                processing_status,
                attempt_count,
                received_at,
                created_at,
                updated_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'RECEIVED', 0,
                    CURRENT_TIMESTAMP(6),
                    CURRENT_TIMESTAMP(6),
                    CURRENT_TIMESTAMP(6))
            ON DUPLICATE KEY UPDATE id = id
            """,
            recordId,
            institutionId,
            PROVIDER,
            "WHATSAPP_INBOUND",
            providerEventId,
            idempotencyKey,
            payloadHash,
            payloadJson
    );

    return jdbcTemplate.queryForObject("""
            SELECT id
            FROM integration_event
            WHERE institution_id = ?
              AND provider = ?
              AND idempotency_key = ?
            """,
            String.class,
            institutionId,
            PROVIDER,
            idempotencyKey
    );
}

    /**
     * Atomically claim the oldest pending event.
     * MySQL SKIP LOCKED prevents two workers from claiming the same row.
     */
    @Transactional
    public Optional<QueuedInboundEvent> claimNext(String institutionId) {

        List<QueuedInboundEvent> events = jdbcTemplate.query("""
                SELECT id, sanitized_payload
                FROM integration_event
                WHERE institution_id = ?
                  AND provider = ?
                  AND processing_status = 'RECEIVED'
                ORDER BY received_at ASC
                LIMIT 1
                FOR UPDATE SKIP LOCKED
                """,
                (rs, rowNum) -> new QueuedInboundEvent(
                        rs.getString("id"),
                        rs.getString("sanitized_payload")
                ),
                institutionId,
                PROVIDER
        );

        if (events.isEmpty()) {
            return Optional.empty();
        }

        QueuedInboundEvent event = events.get(0);

        int updated = jdbcTemplate.update("""
                UPDATE integration_event
                SET processing_status = 'PROCESSING',
                    attempt_count = attempt_count + 1,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE id = ?
                  AND processing_status = 'RECEIVED'
                """,
                event.id()
        );

        return updated == 1
                ? Optional.of(event)
                : Optional.empty();
    }

    @Transactional
    public void markProcessed(String eventId) {
        jdbcTemplate.update("""
                UPDATE integration_event
                SET processing_status = 'PROCESSED',
                    processed_at = CURRENT_TIMESTAMP(6),
                    updated_at = CURRENT_TIMESTAMP(6),
                    last_error_code = NULL
                WHERE id = ?
                  AND processing_status = 'PROCESSING'
                """,
                eventId
        );
    }

    @Transactional
    public void markFailed(String eventId, String errorCode) {
        jdbcTemplate.update("""
                UPDATE integration_event
                SET processing_status = 'FAILED',
                    last_error_code = ?,
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE id = ?
                  AND processing_status = 'PROCESSING'
                """,
                errorCode,
                eventId
        );
    }

    /**
     * The MVP uses one local application instance.
     * On restart, recover jobs left PROCESSING by a terminated process.
     */
    @Transactional
    public int recoverProcessingEvents(String institutionId) {
        return jdbcTemplate.update("""
                UPDATE integration_event
                SET processing_status = 'RECEIVED',
                    last_error_code = 'RECOVERED_AFTER_RESTART',
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE institution_id = ?
                  AND provider = ?
                  AND processing_status = 'PROCESSING'
                """,
                institutionId,
                PROVIDER
        );
    }

    private String toSanitizedJson(InboundMessage inbound) {

    String occurredAt = inbound.occurredAt() == null
            ? null
            : inbound.occurredAt().toString();

    return "{"
            + "\"provider\":" + jsonString(inbound.provider()) + ","
            + "\"externalMessageId\":" + jsonString(inbound.externalMessageId()) + ","
            + "\"externalConversationId\":" + jsonString(inbound.externalConversationId()) + ","
            + "\"senderPhone\":" + jsonString(inbound.senderPhone()) + ","
            + "\"senderDisplayName\":" + jsonString(inbound.senderDisplayName()) + ","
            + "\"messageType\":" + jsonString(inbound.messageType()) + ","
            + "\"bodyText\":" + jsonString(inbound.bodyText()) + ","
            + "\"mediaReference\":" + jsonString(inbound.mediaReference()) + ","
            + "\"mediaMimeType\":" + jsonString(inbound.mediaMimeType()) + ","
            + "\"occurredAt\":" + jsonString(occurredAt)
            + "}";
}

private String jsonString(String value) {

    if (value == null) {
        return "null";
    }

    StringBuilder json = new StringBuilder("\"");

    for (int i = 0; i < value.length(); i++) {

        char character = value.charAt(i);

        switch (character) {
            case '"' -> json.append("\\\"");
            case '\\' -> json.append("\\\\");
            case '\b' -> json.append("\\b");
            case '\f' -> json.append("\\f");
            case '\n' -> json.append("\\n");
            case '\r' -> json.append("\\r");
            case '\t' -> json.append("\\t");

            default -> {
                if (character < 0x20) {
                    json.append(String.format(
                            "\\u%04x",
                            (int) character
                    ));
                } else {
                    json.append(character);
                }
            }
        }
    }

    return json.append('"').toString();
}

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(digest);

        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "SHA-256 is unavailable.",
                    exception
            );
        }
    }

    public record QueuedInboundEvent(
        String id,
        String payloadJson
) {}
}
