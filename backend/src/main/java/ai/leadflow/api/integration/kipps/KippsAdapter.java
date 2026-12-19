package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.integration.messaging.InboundMessage;
import ai.leadflow.api.integration.messaging.MessagingProvider;
import ai.leadflow.api.integration.messaging.ProviderReply;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Translates the currently observed Kipps API Function contract.
 *
 * Confirmed inbound fields:
 * - message
 * - eventId (optional in our test contract)
 * - messageId (optional in our test contract)
 *
 * Sender phone, conversation ID and timestamp are intentionally
 * not inferred because they have not been confirmed in the live
 * API Function request payload.
 */
@Component
public class KippsAdapter implements MessagingProvider {

    private static final String PROVIDER = "KIPPS";
    private static final int MAX_MESSAGE_LENGTH = 4000;
    private static final int MAX_ID_LENGTH = 160;

    @Override
    public String providerCode() {
        return PROVIDER;
    }

    @Override
    public InboundMessage parseInbound(Map<String, Object> payload) {

	String senderPhone = optionalPhone(payload);

        if (payload == null) {
            throw new IllegalArgumentException(
                    "Kipps payload is required."
            );
        }

        String message = requiredText(
                payload,
                "message",
                MAX_MESSAGE_LENGTH
        );

        String eventId = optionalText(
                payload,
                "eventId",
                MAX_ID_LENGTH
        );

        String messageId = optionalText(
                payload,
                "messageId",
                MAX_ID_LENGTH
        );

        String externalMessageId =
                eventId != null ? eventId : messageId;

	return new InboundMessage(
        PROVIDER,
        externalMessageId,
        null,
        senderPhone,
        null,
        "TEXT",
        message,
        null,
        null,
        null
);
    }

    @Override
    public Map<String, Object> toFunctionResponse(
            ProviderReply reply
    ) {

        if (reply == null) {
            throw new IllegalArgumentException(
                    "Provider reply is required."
            );
        }

        String status = requireResponseText(
                reply.status(),
                "status",
                40
        );

        String responseText = requireResponseText(
                reply.text(),
                "reply",
                MAX_MESSAGE_LENGTH
        );

        String requestId = requireResponseText(
                reply.requestId(),
                "requestId",
                100
        );

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", status);
        response.put("reply", responseText);
        response.put("requestId", requestId);

        return Map.copyOf(response);
    }

    private String requiredText(
            Map<String, Object> payload,
            String field,
            int maxLength
    ) {
        Object value = payload.get(field);

        if (!(value instanceof String text)
                || text.isBlank()
                || text.length() > maxLength) {

            throw new IllegalArgumentException(
                    "A valid " + field + " field is required."
            );
        }

        return text.trim();
    }

private String optionalPhone(Map<String, Object> payload) {
    Object value = payload.get("sender_phone");

    if (value == null) {
        return null;
    }

    if (!(value instanceof String phone) || phone.length() > 40) {
        throw new IllegalArgumentException(
                "Invalid sender_phone field."
        );
    }

    String candidate = phone.trim();

    return candidate.isBlank() ? null : candidate;
}

    private String optionalText(
            Map<String, Object> payload,
            String field,
            int maxLength
    ) {
        if (!payload.containsKey(field)
                || payload.get(field) == null) {
            return null;
        }

        Object value = payload.get(field);

        if (!(value instanceof String text)
                || text.isBlank()
                || text.length() > maxLength) {

            throw new IllegalArgumentException(
                    "Invalid " + field + " field."
            );
        }

        return text.trim();
    }

    private String requireResponseText(
            String value,
            String field,
            int maxLength
    ) {
        if (value == null
                || value.isBlank()
                || value.length() > maxLength) {

            throw new IllegalArgumentException(
                    "Invalid response field: " + field
            );
        }

        return value.trim();
    }
}