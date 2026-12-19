package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.lead.Lead;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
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

        Map<String, Object> payload =
                mapper.toContactPayload(lead);

        assertEquals("+919876543210", payload.get("phone_number"));
        assertEquals("Kishan", payload.get("first_name"));
        assertEquals("Kumar", payload.get("last_name"));
        assertEquals("kishan@example.com", payload.get("email"));
        assertEquals("WHATSAPP", payload.get("source"));

        assertEquals(
                Set.of(
                        "phone_number",
                        "first_name",
                        "last_name",
                        "email",
                        "source"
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
    void omitsNullAndBlankOptionalFields() throws Exception {

        Lead lead = newLead();

        lead.setPhoneE164("+919876543210");
        lead.setFirstName(" Kishan ");
        lead.setLastName(" ");
        lead.setEmail(null);
        lead.setSource(null);

        Map<String, Object> payload =
                mapper.toContactPayload(lead);

        assertEquals("Kishan", payload.get("first_name"));
        assertFalse(payload.containsKey("last_name"));
        assertFalse(payload.containsKey("email"));
        assertFalse(payload.containsKey("source"));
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

    private Lead newLead() throws Exception {

        Constructor<Lead> constructor =
                Lead.class.getDeclaredConstructor();

        constructor.setAccessible(true);

        return constructor.newInstance();
    }
}