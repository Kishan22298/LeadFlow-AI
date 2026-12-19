package ai.leadflow.api.integration.kipps;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class KippsContactsClientTest {

    private static final String BASE_URL =
            "https://backend.kipps.ai";

    private static final String API_KEY = "test-api-key";

    private static final String PHONE = "+919876543210";

    private static final String CONTACT_ID =
            "12345678-1234-1234-1234-123456789012";

    private static final String CONTACT_PATH =
            "/api/v1/contacts/contacts/";

    private MockRestServiceServer server;

    private KippsContactsClient client;

    @BeforeEach
    void setUp() {

        RestClient.Builder builder = RestClient.builder();

        server = MockRestServiceServer
                .bindTo(builder)
                .build();

        client = new KippsContactsClient(
                builder,
                BASE_URL,
                API_KEY
        );
    }

    @Test
    void findsExistingContactByExactPhoneNumber() {

        server.expect(requestTo(org.hamcrest.Matchers.containsString(
                        CONTACT_PATH
                )))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(
                        "Authorization",
                        "Api-Key " + API_KEY
                ))
                .andExpect(queryParam("search", PHONE))
                .andRespond(withSuccess("""
                        {
                            "count": 1,
                            "next": null,
                            "previous": null,
                            "results": [
                                {
                                    "id": "%s",
                                    "phone_number": "%s"
                                }
                            ]
                        }
                        """.formatted(CONTACT_ID, PHONE),
                        MediaType.APPLICATION_JSON
                ));

        Optional<String> result =
                client.findContactIdByPhone(PHONE);

        assertEquals(Optional.of(CONTACT_ID), result);

        server.verify();
    }

    @Test
    void returnsEmptyWhenContactDoesNotExist() {

        server.expect(requestTo(org.hamcrest.Matchers.containsString(
                        CONTACT_PATH
                )))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                            "count": 0,
                            "next": null,
                            "previous": null,
                            "results": []
                        }
                        """, MediaType.APPLICATION_JSON));

        Optional<String> result =
                client.findContactIdByPhone(PHONE);

        assertTrue(result.isEmpty());

        server.verify();
    }

    @Test
void createsContactSuccessfully() {

    Map<String, Object> payload = Map.of(
            "first_name", "Kishan",
            "last_name", "Kumar",
            "phone_number", PHONE,
            "email", "kishan@example.com",
            "source", "WHATSAPP",
            "custom_fields", Map.of(
                    "LeadFlow ID", "leadflow-test-001",
                    "Lead Score", new BigDecimal("87.50"),
                    "Preferred Language", "English",
                    "Sales Stage", "QUALIFIED"
            )
    );

    server.expect(requestTo(
                    BASE_URL + CONTACT_PATH
            ))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header(
                    "Authorization",
                    "Api-Key " + API_KEY
            ))
            .andExpect(content().json("""
                    {
                        "first_name": "Kishan",
                        "last_name": "Kumar",
                        "phone_number": "+919876543210",
                        "email": "kishan@example.com",
                        "source": "WHATSAPP",
                        "custom_fields": {
                            "LeadFlow ID": "leadflow-test-001",
                            "Lead Score": 87.50,
                            "Preferred Language": "English",
                            "Sales Stage": "QUALIFIED"
                        }
                    }
                    """))
            .andRespond(withStatus(HttpStatus.CREATED)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("""
                            {
                                "id": "%s",
                                "phone_number": "%s",
                                "first_name": "Kishan"
                            }
                            """.formatted(CONTACT_ID, PHONE)
                    ));

    Map<String, Object> response =
            client.createContact(payload);

    assertEquals(CONTACT_ID, response.get("id"));

    server.verify();
}

@Test
void updatesExistingContactUsingPatch() {

    Map<String, Object> payload = Map.of(
            "first_name", "Kishan",
            "tags", java.util.List.of("JAVA_INTERESTED"),
            "custom_fields", Map.of(
                    "LeadFlow ID", "leadflow-test-002",
                    "Lead Score", new BigDecimal("62.00"),
                    "Preferred Language", "Hindi",
                    "Sales Stage", "CONTACTED"
            )
    );

    server.expect(requestTo(
                    BASE_URL + CONTACT_PATH + CONTACT_ID + "/"
            ))
            .andExpect(method(HttpMethod.PATCH))
            .andExpect(header(
                    "Authorization",
                    "Api-Key " + API_KEY
            ))
            .andExpect(content().json("""
                    {
                        "first_name": "Kishan",
                        "tags": ["JAVA_INTERESTED"],
                        "custom_fields": {
                            "LeadFlow ID": "leadflow-test-002",
                            "Lead Score": 62.00,
                            "Preferred Language": "Hindi",
                            "Sales Stage": "CONTACTED"
                        }
                    }
                    """))
            .andRespond(withSuccess("""
                    {
                        "id": "%s",
                        "first_name": "Kishan"
                    }
                    """.formatted(CONTACT_ID),
                    MediaType.APPLICATION_JSON
            ));

    Map<String, Object> response =
            client.updateContact(CONTACT_ID, payload);

    assertEquals(CONTACT_ID, response.get("id"));

    server.verify();
}

@Test
void retrievesExistingContactWithTagsAndCustomFields() {

    server.expect(requestTo(
                    BASE_URL + CONTACT_PATH + CONTACT_ID + "/"
            ))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header(
                    "Authorization",
                    "Api-Key " + API_KEY
            ))
            .andRespond(withSuccess("""
                    {
                        "id": "%s",
                        "phone_number": "%s",
                        "tags": [
                            {
                                "id": "tag-001",
                                "name": "leadflow-managed"
                            },
                            {
                                "id": "tag-002",
                                "name": "leadflow-p0-test"
                            }
                        ],
                        "custom_fields": {
                            "Course Interest": "Java Spring Boot",
                            "Lead Category": "New Lead"
                        }
                    }
                    """.formatted(CONTACT_ID, PHONE),
                    MediaType.APPLICATION_JSON
            ));

    Map<String, Object> response =
            client.getContactById(CONTACT_ID);

    assertEquals(CONTACT_ID, response.get("id"));

    assertInstanceOf(
            java.util.List.class,
            response.get("tags")
    );

    assertInstanceOf(
            Map.class,
            response.get("custom_fields")
    );

    server.verify();
}

    @Test
    void rejectsContactCreationWithoutPhoneNumber() {

        Map<String, Object> payload = Map.of(
                "first_name", "Kishan"
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> client.createContact(payload)
        );

        server.verify();
    }

    @Test
    void refusesApiCallWhenDeveloperKeyIsMissing() {

        KippsContactsClient unconfiguredClient =
                new KippsContactsClient(
                        RestClient.builder(),
                        BASE_URL,
                        ""
                );

        assertThrows(
                IllegalStateException.class,
                () -> unconfiguredClient.findContactIdByPhone(PHONE)
        );

        server.verify();
    }

    @Test
    void propagatesKippsAuthenticationFailure() {

        server.expect(requestTo(org.hamcrest.Matchers.containsString(
                        CONTACT_PATH
                )))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThrows(
                RestClientResponseException.class,
                () -> client.findContactIdByPhone(PHONE)
        );

        server.verify();
    }
}