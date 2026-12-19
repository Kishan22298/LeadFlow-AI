
package ai.leadflow.api.integration.kipps;

import tools.jackson.databind.JsonNode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ai.leadflow.api.integration.messaging.InboundMessage;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/integrations/kipps")
public class KippsInboundController {

    private static final Logger log =
            LoggerFactory.getLogger(KippsInboundController.class);

    private final String configuredApiKey;
    private final String institutionId;
    private final KippsInboundEventStore eventStore;
    private final KippsAdapter kippsAdapter;


    public KippsInboundController(
            @Value("${leadflow.integrations.kipps.api-key:}")
            String configuredApiKey,

            @Value("${leadflow.institution.id}")
            String institutionId,

            KippsAdapter kippsAdapter,
            KippsInboundEventStore eventStore
    ) {
        this.configuredApiKey = configuredApiKey;
        this.institutionId = institutionId;
        this.eventStore = eventStore;
        this.kippsAdapter = kippsAdapter;
    }

    @PostMapping(
            value = "/inbound",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<KippsInboundResponse> receiveMessage(
            @RequestHeader(
                    value = "X-LeadFlow-API-Key",
                    required = false
            ) String suppliedApiKey,

            @RequestBody JsonNode payload
    ) {

        String requestId = UUID.randomUUID().toString();

        if (configuredApiKey == null || configuredApiKey.isBlank()) {
            return ResponseEntity
                    .status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new KippsInboundResponse(
                            "error",
                            "Integration authentication is not configured.",
                            requestId
                    ));
        }

        if (!isAuthorized(suppliedApiKey)) {
            return ResponseEntity
                    .status(HttpStatus.UNAUTHORIZED)
                    .body(new KippsInboundResponse(
                            "error",
                            "Invalid integration credentials.",
                            requestId
                    ));
        }

if (payload == null || !payload.isObject()) {
    return ResponseEntity
            .badRequest()
            .body(new KippsInboundResponse(
                    "error",
                    "A valid JSON object is required.",
                    requestId
            ));
}

Map<String, Object> providerPayload = new LinkedHashMap<>();

providerPayload.put("message", adapterValue(payload.get("message")));
providerPayload.put("eventId", adapterValue(payload.get("eventId")));
providerPayload.put("messageId", adapterValue(payload.get("messageId")));
providerPayload.put("sender_phone", adapterValue(payload.get("sender_phone")));

InboundMessage inbound;

try {
    inbound = kippsAdapter.parseInbound(providerPayload);
} catch (IllegalArgumentException exception) {
    return ResponseEntity
            .badRequest()
            .body(new KippsInboundResponse(
                    "error",
                    exception.getMessage(),
                    requestId
            ));
}

// Persist the normalized inbound message before acknowledging Kipps.
String storedEventId = eventStore.enqueue(
        institutionId,
        inbound
);

        log.info(
                "Kipps inbound event accepted. requestId={}, eventRecordId={}, providerEventIdPresent={}",
                requestId,
                storedEventId,
                inbound.externalMessageId() != null
        );

        return ResponseEntity.ok(
                new KippsInboundResponse(
                        "accepted",
                        "Thanks for contacting the admissions team. "
                                + "LeadFlow received your message successfully.",
                        requestId
                )
        );
    }

    private Object adapterValue(JsonNode value) {

    if (value == null || value.isNull()) {
        return null;
    }

    return value.isTextual() ? value.asText() : value;
}

    private boolean isAuthorized(String suppliedApiKey) {

        if (suppliedApiKey == null || suppliedApiKey.isBlank()) {
            return false;
        }

        return MessageDigest.isEqual(
                configuredApiKey.getBytes(StandardCharsets.UTF_8),
                suppliedApiKey.getBytes(StandardCharsets.UTF_8)
        );
    }
}
