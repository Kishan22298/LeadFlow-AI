package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.lead.Lead;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.lang.reflect.Constructor;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class KippsContactMapperTest {

    private KippsContactMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = new KippsContactMapper();
    }

    @Test
    void mapsStandardLeadFieldsAndWhatsappSource() throws Exception {

        Lead lead = newLead();

        lead.setPhoneE164("+919876543210");
        lead.setFirstName("Kishan");
        lead.setLastName("Kumar");
        lead.setEmail("kishan@example.com");
        lead.setSource("WHATSAPP");

        // Keep this test focused on standard contact fields.
        lead.setLeadScore(null);
        lead.setLeadStatus(null);

        Map<String, Object> payload =
                mapper.toContactPayload(lead);

        assertEquals("+919876543210", payload.get("phone_number"));
        assertEquals("Kishan", payload.get("first_name"));
        assertEquals("Kumar", payload.get("last_name"));
        assertEquals("kishan@example.com", payload.get("email"));
        assertEquals("WHATSAPP", payload.get("source"));

        assertEquals(
        List.of("leadflow-managed"),
        payload.get("tags")
        );

        assertEquals(
                Set.of(
                        "phone_number",
                        "first_name",
                        "last_name",
                        "email",
                        "source",
                        "tags"
                ),
                payload.keySet()
        );
    }

    @Test
    void mapsSupportedSourceCaseInsensitively() throws Exception {

        Lead lead = newLead();

        lead.setPhoneE164("+919876543210");
        lead.setFirstName("Kishan");
        lead.setSource("whatsapp");

        Map<String, Object> payload =
                mapper.toContactPayload(lead);

        assertEquals("WHATSAPP", payload.get("source"));
    }

    @Test
    void omitsUnsupportedOtherSource() throws Exception {

        Lead lead = newLead();

        lead.setPhoneE164("+919876543210");
        lead.setFirstName("Kishan");
        lead.setSource("OTHER");

        Map<String, Object> payload =
                mapper.toContactPayload(lead);

        assertFalse(payload.containsKey("source"));
        assertEquals("+919876543210", payload.get("phone_number"));
    }

    @Test
    void mapsAvailableKippsCustomFields() throws Exception {

        Lead lead = newLead();

        lead.setPhoneE164("+919876543210");
        lead.setId("leadflow-test-001");
        lead.setLeadScore(new BigDecimal("87.50"));
        lead.setPreferredLanguage("English");
        lead.setLeadStatus(" qualified ");

        Map<String, Object> payload =
                mapper.toContactPayload(lead);

        assertTrue(payload.containsKey("custom_fields"));

        Map<String, Object> customFields =
                customFields(payload);

        assertEquals(
                "leadflow-test-001",
                customFields.get("LeadFlow ID")
        );

        assertEquals(
                new BigDecimal("87.50"),
                customFields.get("Lead Score")
        );

        assertEquals(
                "English",
                customFields.get("Preferred Language")
        );

        assertEquals(
                "QUALIFIED",
                customFields.get("Sales Stage")
        );

        assertEquals(4, customFields.size());
    }

    @Test
    void omitsUnsupportedSalesStage() throws Exception {

        Lead lead = newLead();

        lead.setPhoneE164("+919876543210");
        lead.setId("leadflow-test-002");
        lead.setLeadScore(null);
        lead.setPreferredLanguage(null);
        lead.setLeadStatus("FOLLOW_UP");

        Map<String, Object> payload =
                mapper.toContactPayload(lead);

        Map<String, Object> customFields =
                customFields(payload);

        assertEquals(
                "leadflow-test-002",
                customFields.get("LeadFlow ID")
        );

        assertFalse(customFields.containsKey("Sales Stage"));
    }

    @Test
    void omitsNullAndBlankOptionalFields() throws Exception {

        Lead lead = newLead();

        lead.setPhoneE164("+919876543210");
        lead.setFirstName(" Kishan ");
        lead.setLastName(" ");
        lead.setEmail(null);
        lead.setSource(null);
        lead.setPreferredLanguage(" ");
        lead.setLeadScore(null);
        lead.setLeadStatus(null);

        Map<String, Object> payload =
                mapper.toContactPayload(lead);

        assertEquals("Kishan", payload.get("first_name"));
        assertFalse(payload.containsKey("last_name"));
        assertFalse(payload.containsKey("email"));
        assertFalse(payload.containsKey("source"));
        assertFalse(payload.containsKey("custom_fields"));
    }

    @Test
    void rejectsMissingPhoneNumber() throws Exception {

        Lead lead = newLead();
        lead.setFirstName("Kishan");

        assertThrows(
                IllegalArgumentException.class,
                () -> mapper.toContactPayload(lead)
        );
    }

    @Test
    void rejectsNullLead() {

        assertThrows(
                IllegalArgumentException.class,
                () -> mapper.toContactPayload(null)
        );
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> customFields(
            Map<String, Object> payload
    ) {
        Object value = payload.get("custom_fields");

        assertNotNull(value);
        assertInstanceOf(Map.class, value);

        return (Map<String, Object>) value;
    }

    private Lead newLead() throws Exception {

        Constructor<Lead> constructor =
                Lead.class.getDeclaredConstructor();

        constructor.setAccessible(true);

        return constructor.newInstance();
    }
}