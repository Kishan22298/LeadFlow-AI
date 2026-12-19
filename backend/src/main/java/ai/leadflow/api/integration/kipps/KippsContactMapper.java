package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.lead.Lead;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.List;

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

    private static final Set<String> SUPPORTED_SALES_STAGES = Set.of(
            "NEW",
            "CONTACTED",
            "QUALIFYING",
            "QUALIFIED",
            "CONVERTED",
            "LOST"
    );

    /**
     * Maps LeadFlow lead data into the documented Kipps contact request.
     *
     * Optional fields are omitted when unavailable. This avoids accidentally
     * overwriting existing Kipps contact information with null or blank data.
     *
     * Custom fields use their exact Kipps display names as keys.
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

        // Standard Kipps contact fields.
        payload.put("phone_number", phoneNumber);
        // Mark contacts synchronized by LeadFlow.
        payload.put("tags", List.of("leadflow-managed"));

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

        // Kipps custom fields.
        Map<String, Object> customFields = new LinkedHashMap<>();

        putIfPresent(
                customFields,
                "LeadFlow ID",
                lead.getId()
        );

        if (lead.getLeadScore() != null) {
            customFields.put("Lead Score", lead.getLeadScore());
        }

        putIfPresent(
                customFields,
                "Preferred Language",
                lead.getPreferredLanguage()
        );

        String salesStage = normalize(lead.getLeadStatus());

        if (salesStage != null) {
            salesStage = salesStage.toUpperCase(Locale.ROOT);

            if (SUPPORTED_SALES_STAGES.contains(salesStage)) {
                customFields.put("Sales Stage", salesStage);
            }
        }

        if (!customFields.isEmpty()) {
            payload.put("custom_fields", customFields);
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