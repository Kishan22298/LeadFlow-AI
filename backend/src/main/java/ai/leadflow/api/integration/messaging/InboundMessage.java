package ai.leadflow.api.integration.messaging;

import java.time.Instant;

/**
 * Provider-neutral representation of an incoming customer message.
 *
 * Provider-specific payload fields are normalized by the adapter.
 * Metadata that has not been supplied by the provider remains null.
 */
public record InboundMessage(
        String provider,
        String externalMessageId,
        String externalConversationId,
        String senderPhone,
        String senderDisplayName,
        String messageType,
        String bodyText,
        String mediaReference,
        String mediaMimeType,
        Instant occurredAt
) {
}