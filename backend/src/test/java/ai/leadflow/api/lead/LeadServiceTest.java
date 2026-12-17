package ai.leadflow.api.lead;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class LeadServiceTest {

    private static final String INSTITUTION_ID =
            "11111111-1111-4111-8111-111111111111";

    @Autowired
    private LeadService leadService;

    @Autowired
    private LeadRepository leadRepository;

    @Test
    void createsLeadWithNormalizedPhoneNumber() {

        Lead lead = leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        "98765 43210",
                        "Aarav",
                        "Sharma",
                        "aarav@example.test",
                        "English",
                        "WHATSAPP"
                )
        );

        assertNotNull(lead.getId());
        assertEquals("+919876543210", lead.getPhoneE164());
        assertEquals("+919876543210", lead.getActivePhoneE164());
        assertEquals("Aarav", lead.getFirstName());
        assertEquals("NEW", lead.getLeadStatus());
        assertEquals("ACTIVE", lead.getRetentionStatus());
    }

    @Test
    void duplicatePhoneReturnsExistingLead() {

        Lead first = leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        "98765 43210",
                        "Aarav",
                        null,
                        null,
                        "English",
                        "WHATSAPP"
                )
        );

        Lead second = leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        "+91 98765 43210",
                        "Different Name",
                        null,
                        null,
                        "Hindi",
                        "KIPPS"
                )
        );

        assertEquals(first.getId(), second.getId());

        assertEquals(
                1,
                leadRepository.count()
        );

        // Existing identity is returned without overwriting
        // its original profile details.
        assertEquals("Aarav", second.getFirstName());
    }

    @Test
    void differentPhoneNumbersCreateDifferentLeads() {

        Lead first = leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        "98765 43210",
                        "Aarav",
                        null,
                        null,
                        null,
                        "WHATSAPP"
                )
        );

        Lead second = leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        "87654 32109",
                        "Riya",
                        null,
                        null,
                        null,
                        "WHATSAPP"
                )
        );

        assertNotEquals(first.getId(), second.getId());
        assertEquals(2, leadRepository.count());
    }

    @Test
    void invalidPhoneDoesNotCreateLead() {

        assertThrows(
                InvalidPhoneNumberException.class,
                () -> leadService.createLead(
                        INSTITUTION_ID,
                        new LeadCreationCommand(
                                "12345",
                                "Test",
                                null,
                                null,
                                null,
                                "WHATSAPP"
                        )
                )
        );

        assertEquals(0, leadRepository.count());
    }

    @Test
    void leadLookupIsScopedToInstitution() {

        Lead lead = leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        "98765 43210",
                        "Aarav",
                        null,
                        null,
                        null,
                        "WHATSAPP"
                )
        );

        assertTrue(
                leadService.findLead(INSTITUTION_ID, lead.getId()).isPresent()
        );

        assertTrue(
                leadService.findLead(
                        "22222222-2222-4222-8222-222222222222",
                        lead.getId()
                ).isEmpty()
        );
    }

        @Test
        void softDeletedLeadIsNotReturnedByNormalLookup() {

        Lead lead = leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        "98765 43210", "Aarav", null,
                        null, null, "WHATSAPP"
                )
        );

        // Soft-delete the lead and release its active phone number.
        lead.setDeletedAt(LocalDateTime.now());
        lead.setActivePhoneE164(null);

        leadRepository.saveAndFlush(lead);

        assertTrue(
                leadService.findLead(
                        INSTITUTION_ID,
                        lead.getId()
                ).isEmpty(),
                "Soft-deleted leads must not be returned."
        );
        }
}