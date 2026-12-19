package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.integration.messaging.InboundMessage;
import ai.leadflow.api.integration.messaging.ProviderReply;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class KippsAdapterTest {

    private final KippsAdapter adapter = new KippsAdapter();

    @Test
    void parsesObservedKippsInboundPayload() {

        Map<String, Object> payload = Map.of(
                "message", "Hi",
                "eventId", "test-event-001"
        );

        InboundMessage message = adapter.parseInbound(payload);

        assertEquals("KIPPS", message.provider());
        assertEquals("test-event-001", message.externalMessageId());
        assertEquals("Hi", message.bodyText());
        assertEquals("TEXT", message.messageType());

        // These fields have not been confirmed in the observed
        // live API Function payload and must not be invented.
        assertNull(message.senderPhone());
        assertNull(message.externalConversationId());
        assertNull(message.occurredAt());
    }

    @Test
    void supportsMessageIdWhenEventIdIsAbsent() {

        Map<String, Object> payload = Map.of(
                "message", "Hello",
                "messageId", "test-message-002"
        );

        InboundMessage message = adapter.parseInbound(payload);

        assertEquals(
                "test-message-002",
                message.externalMessageId()
        );
    }

    @Test
    void rejectsMissingMessage() {

        Map<String, Object> payload = Map.of(
                "eventId", "test-event-003"
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> adapter.parseInbound(payload)
        );
    }

    @Test
    void rejectsBlankMessage() {

        Map<String, Object> payload = Map.of(
                "message", "   "
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> adapter.parseInbound(payload)
        );
    }

    @Test
    void convertsLeadFlowReplyToKippsResponseContract() {

        ProviderReply reply = new ProviderReply(
                "accepted",
                "Thanks for contacting admissions.",
                "request-001"
        );

        Map<String, Object> response =
                adapter.toFunctionResponse(reply);

        assertEquals("accepted", response.get("status"));
        assertEquals(
                "Thanks for contacting admissions.",
                response.get("reply")
        );
        assertEquals("request-001", response.get("requestId"));
    }

    @Test
void parsesSenderPhoneWhenProvided() {

    Map<String, Object> payload = Map.of(
            "message", "Hello",
            "sender_phone", "+919876543210"
    );

    InboundMessage message = adapter.parseInbound(payload);

    assertEquals("+919876543210", message.senderPhone());
}

@Test
void treatsBlankSenderPhoneAsMissing() {

    Map<String, Object> payload = Map.of(
            "message", "Hello",
            "sender_phone", ""
    );

    InboundMessage message = adapter.parseInbound(payload);

    assertNull(message.senderPhone());
}

}