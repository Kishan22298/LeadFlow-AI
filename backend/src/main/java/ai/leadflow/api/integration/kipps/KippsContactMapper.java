package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.lead.Lead;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
public class KippsContactMapper {

    private static final Set<String> SUPPORTED_SOURCES = Set.of(
            "CSV",
            "META_ADS",
            "GOOGLE_ADS",
            "ZOHO_CRM",
            "LINKEDIN_ADS",
            "GOOGLE_SHEET",
            "WEB_CALL",
            "PHONE_CALL",
            "WHATSAPP",
            "WORKFLOW_WEBHOOK",
            "VOICE_CALL",
            "MANUAL",
            "MCP"
    );

    /**
     * Maps LeadFlow lead data into the documented Kipps contact request.
     *
     * Null or blank optional fields are omitted to avoid accidentally
     * overwriting existing Kipps contact information during PATCH.
     */
    public Map<String, Object> toContactPayload(Lead lead) {

        if (lead == null) {
            throw new IllegalArgumentException(
                    "Lead is required for Kipps contact mapping."
            );
        }

        String phoneNumber = normalize(lead.getPhoneE164());

        if (phoneNumber == null) {
            throw new IllegalArgumentException(
                    "Lead phone number is required for Kipps contact mapping."
            );
        }

        Map<String, Object> payload = new LinkedHashMap<>();

        payload.put("phone_number", phoneNumber);

        putIfPresent(payload, "first_name", lead.getFirstName());
        putIfPresent(payload, "last_name", lead.getLastName());
        putIfPresent(payload, "email", lead.getEmail());

        String source = normalize(lead.getSource());

        if (source != null) {
            source = source.toUpperCase(Locale.ROOT);

            if (SUPPORTED_SOURCES.contains(source)) {
                payload.put("source", source);
            }
        }

        return payload;
    }

    private void putIfPresent(
            Map<String, Object> payload,
            String key,
            String value
    ) {
        String normalized = normalize(value);

        if (normalized != null) {
            payload.put(key, normalized);
        }
    }

    private String normalize(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }
}