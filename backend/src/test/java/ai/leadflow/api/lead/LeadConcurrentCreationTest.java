package ai.leadflow.api.lead;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class LeadConcurrentCreationTest {

    private static final String INSTITUTION_ID =
            "11111111-1111-4111-8111-111111111111";

    @Autowired
    private LeadService leadService;

    @Autowired
    private LeadRepository leadRepository;

    @Autowired
    private PhoneNumberNormalizer phoneNumberNormalizer;

    private String testPhone;

    @AfterEach
    void cleanup() {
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
    void concurrentRequestsCreateOnlyOneActiveLead() throws Exception {

        testPhone = "98765" + String.format(
                "%05d",
                ThreadLocalRandom.current().nextInt(100000)
        );

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<Lead> firstRequest = executor.submit(() -> {
                ready.countDown();

                if (!start.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Concurrent start timed out."
                    );
                }

                return leadService.createLead(
                        INSTITUTION_ID,
                        new LeadCreationCommand(
                                testPhone, "Aarav", null,
                                null, "English", "WHATSAPP"
                        )
                );
            });

            Future<Lead> secondRequest = executor.submit(() -> {
                ready.countDown();

                if (!start.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Concurrent start timed out."
                    );
                }

                return leadService.createLead(
                        INSTITUTION_ID,
                        new LeadCreationCommand(
                                testPhone, "Aarav", null,
                                null, "English", "KIPPS"
                        )
                );
            });

            assertTrue(
                    ready.await(5, TimeUnit.SECONDS),
                    "Both requests should be ready."
            );

            start.countDown();

            Lead first = firstRequest.get(15, TimeUnit.SECONDS);
            Lead second = secondRequest.get(15, TimeUnit.SECONDS);

            assertEquals(
                    first.getId(),
                    second.getId(),
                    "Both requests must return the same lead ID."
            );

            String normalizedPhone =
                    phoneNumberNormalizer.normalizeToE164(testPhone);

            Lead persisted = leadRepository
                    .findByInstitutionIdAndActivePhoneE164AndDeletedAtIsNull(
                            INSTITUTION_ID,
                            normalizedPhone
                    )
                    .orElseThrow(() -> new AssertionError(
                            "Expected the concurrently created lead to exist."
                    ));

            assertEquals(first.getId(), persisted.getId());

        } finally {
            start.countDown();
            executor.shutdown();

            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        }
    }
}