package ai.leadflow.api.lead;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("local")
class LeadMySqlIntegrationTest {

    private static final String INSTITUTION_ID =
            "11111111-1111-4111-8111-111111111111";

    @Autowired
    private LeadService leadService;

    @Autowired
    private LeadRepository leadRepository;

    @Autowired
    private PhoneNumberNormalizer phoneNumberNormalizer;

    private String testPhone;

    private String testLeadId;

        @AfterEach
        void cleanup() {

        if (testLeadId != null) {
                leadRepository.deleteById(testLeadId);
                return;
        }

        if (testPhone == null) {
                return;
        }

        String normalizedPhone =
                phoneNumberNormalizer.normalizeToE164(testPhone);

        leadRepository
                .findByInstitutionIdAndActivePhoneE164AndDeletedAtIsNull(
                        INSTITUTION_ID,
                        normalizedPhone
                )
                .ifPresent(leadRepository::delete);
        }

    @Test
    void createsAndPersistsLeadInMySql() {

        testPhone = generateTestPhone();

        Lead created = leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        testPhone,
                        "Aarav",
                        "Sharma",
                        "aarav@example.test",
                        "English",
                        "WHATSAPP"
                )
        );

        assertNotNull(created.getId());
        assertEquals(
                phoneNumberNormalizer.normalizeToE164(testPhone),
                created.getPhoneE164()
        );

        Lead persisted = leadRepository
                .findByInstitutionIdAndActivePhoneE164AndDeletedAtIsNull(
                        INSTITUTION_ID,
                        created.getPhoneE164()
                )
                .orElseThrow();

        assertEquals(created.getId(), persisted.getId());
    }

    @Test
    void duplicatePhoneReturnsSameLeadFromMySql() {

        testPhone = generateTestPhone();

        Lead first = leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        testPhone, "Aarav", null,
                        null, "English", "WHATSAPP"
                )
        );

        Lead second = leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        "+91 " + testPhone,
                        "Different Name",
                        null,
                        null,
                        "Hindi",
                        "KIPPS"
                )
        );

        assertEquals(first.getId(), second.getId());
        assertEquals("Aarav", second.getFirstName());
    }

    @Test
    void lookupDoesNotExposeLeadToAnotherInstitution() {

        testPhone = generateTestPhone();

        Lead created = leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        testPhone, "Riya", null,
                        null, "English", "WHATSAPP"
                )
        );

        assertTrue(
                leadService.findLead(
                        INSTITUTION_ID,
                        created.getId()
                ).isPresent()
        );

        assertTrue(
                leadService.findLead(
                        "22222222-2222-4222-8222-222222222222",
                        created.getId()
                ).isEmpty()
        );
    }

    @Test
    void concurrentRequestsReturnSamePersistedLead() throws Exception {

        testPhone = generateTestPhone();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<Lead> firstRequest = executor.submit(() -> {
                ready.countDown();

                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Concurrent start timed out."
                    );
                }

                return createConcurrentLead("WHATSAPP");
            });

            Future<Lead> secondRequest = executor.submit(() -> {
                ready.countDown();

                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Concurrent start timed out."
                    );
                }

                return createConcurrentLead("KIPPS");
            });

            assertTrue(
                    ready.await(10, TimeUnit.SECONDS),
                    "Both requests should be ready."
            );

            start.countDown();

            Lead first = firstRequest.get(30, TimeUnit.SECONDS);
            Lead second = secondRequest.get(30, TimeUnit.SECONDS);

            assertEquals(
                    first.getId(),
                    second.getId(),
                    "Concurrent requests must return the same lead."
            );

            String normalizedPhone =
                    phoneNumberNormalizer.normalizeToE164(testPhone);

            Lead persisted = leadRepository
                    .findByInstitutionIdAndActivePhoneE164AndDeletedAtIsNull(
                            INSTITUTION_ID,
                            normalizedPhone
                    )
                    .orElseThrow();

            assertEquals(first.getId(), persisted.getId());

        } finally {
            start.countDown();
            executor.shutdown();

            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        }
    }

    @Test
void softDeletedLeadIsNotReturnedFromMySql() {

    testPhone = generateTestPhone();

    Lead created = leadService.createLead(
            INSTITUTION_ID,
            new LeadCreationCommand(
                    testPhone,
                    "Aarav",
                    null,
                    null,
                    "English",
                    "WHATSAPP"
            )
    );

    testLeadId = created.getId();

    created.setDeletedAt(LocalDateTime.now());
    created.setActivePhoneE164(null);

    leadRepository.saveAndFlush(created);

    assertTrue(
            leadService.findLead(
                    INSTITUTION_ID,
                    created.getId()
            ).isEmpty(),
            "Soft-deleted lead must not be returned."
    );

    assertTrue(
            leadService.findLead(
                    "22222222-2222-4222-8222-222222222222",
                    created.getId()
            ).isEmpty(),
            "Another institution must not access the lead."
    );
}

    private Lead createConcurrentLead(String source) {
        return leadService.createLead(
                INSTITUTION_ID,
                new LeadCreationCommand(
                        testPhone,
                        "Aarav",
                        null,
                        null,
                        "English",
                        source
                )
        );
    }

    private String generateTestPhone() {
        return "98765" + String.format(
                "%05d",
                ThreadLocalRandom.current().nextInt(100000)
        );
    }
}
