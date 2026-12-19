package ai.leadflow.api.integration.kipps;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class KippsContactsClient {

    private static final String CONTACTS_PATH =
            "/api/v1/contacts/contacts/";

    private static final ParameterizedTypeReference<Map<String, Object>>
            RESPONSE_TYPE = new ParameterizedTypeReference<>() {};

    private final RestClient restClient;
    private final String apiKey;

    public KippsContactsClient(
            RestClient.Builder restClientBuilder,

            @Value("${leadflow.integrations.kipps.contacts.base-url}")
            String baseUrl,

            @Value("${leadflow.integrations.kipps.contacts.api-key:}")
            String apiKey
    ) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException(
                    "Kipps Contacts API base URL is required."
            );
        }

        this.restClient = restClientBuilder
                .baseUrl(baseUrl.replaceAll("/+$", ""))
                .build();

        this.apiKey = apiKey;
    }

    /**
     * Search Kipps contacts by phone number.
     *
     * Returns the external contact UUID when an exact phone match exists.
     */
    public Optional<String> findContactIdByPhone(String phoneNumber) {

        if (phoneNumber == null || phoneNumber.isBlank()) {
            throw new IllegalArgumentException(
                    "Phone number is required for Kipps contact lookup."
            );
        }

        requireApiKey();

        Map<String, Object> response = restClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path(CONTACTS_PATH)
                        .queryParam("search", phoneNumber)
                        .queryParam("page", 1)
                        .queryParam("page_size", 100)
                        .build()
                )
                .header(
                        HttpHeaders.AUTHORIZATION,
                        "Api-Key " + apiKey
                )
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(RESPONSE_TYPE);

        if (response == null
                || !(response.get("results") instanceof List<?> results)) {
            throw new IllegalStateException(
                    "Kipps returned an invalid contact search response."
            );
        }

        String matchingContactId = null;

        for (Object item : results) {

            if (!(item instanceof Map<?, ?> contact)) {
                continue;
            }

            Object returnedPhone = contact.get("phone_number");

            if (!phoneNumber.equals(returnedPhone)) {
                continue;
            }

            Object returnedId = contact.get("id");

            if (!(returnedId instanceof String contactId)
                    || contactId.isBlank()) {
                throw new IllegalStateException(
                        "Kipps contact matched but its ID was missing."
                );
            }

            if (matchingContactId != null) {
                throw new IllegalStateException(
                        "Multiple Kipps contacts matched the same phone number."
                );
            }

            matchingContactId = contactId;
        }

        if (matchingContactId == null
                && response.get("next") != null) {
            throw new IllegalStateException(
                    "Kipps contact search has additional pages. "
                            + "Refusing to assume the contact does not exist."
            );
        }

        return Optional.ofNullable(matchingContactId);
    }

    /**
 * Fetches a complete Kipps contact by its external UUID.
 *
 * Used before PATCH to preserve existing custom fields and tags.
 */
public Map<String, Object> getContactById(String externalContactId) {

    if (externalContactId == null || externalContactId.isBlank()) {
        throw new IllegalArgumentException(
                "Kipps external contact ID is required."
        );
    }

    requireApiKey();

    Map<String, Object> response = restClient.get()
            .uri(CONTACTS_PATH + "{id}/", externalContactId)
            .header(
                    HttpHeaders.AUTHORIZATION,
                    "Api-Key " + apiKey
            )
            .accept(MediaType.APPLICATION_JSON)
            .retrieve()
            .body(RESPONSE_TYPE);

    if (response == null) {
        throw new IllegalStateException(
                "Kipps returned an empty contact detail response."
        );
    }

    return response;
}

    /**
     * Create a new Kipps contact.
     *
     * The phone_number field is mandatory.
     */
    public Map<String, Object> createContact(
            Map<String, Object> contactPayload
    ) {

        validatePhoneNumber(contactPayload);
        requireApiKey();

        Map<String, Object> response = restClient.post()
                .uri(CONTACTS_PATH)
                .header(
                        HttpHeaders.AUTHORIZATION,
                        "Api-Key " + apiKey
                )
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(contactPayload)
                .retrieve()
                .body(RESPONSE_TYPE);

        return response == null ? Map.of() : response;
    }

    /**
     * Partially update an existing Kipps contact.
     *
     * Uses PATCH so unspecified fields are not intentionally overwritten.
     */
    public Map<String, Object> updateContact(
            String externalContactId,
            Map<String, Object> contactPayload
    ) {

        if (externalContactId == null
                || externalContactId.isBlank()) {
            throw new IllegalArgumentException(
                    "Kipps external contact ID is required."
            );
        }

        if (contactPayload == null || contactPayload.isEmpty()) {
            throw new IllegalArgumentException(
                    "Contact update payload cannot be empty."
            );
        }

        requireApiKey();

        Map<String, Object> response = restClient.patch()
                .uri(CONTACTS_PATH + "{id}/", externalContactId)
                .header(
                        HttpHeaders.AUTHORIZATION,
                        "Api-Key " + apiKey
                )
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(contactPayload)
                .retrieve()
                .body(RESPONSE_TYPE);

        return response == null ? Map.of() : response;
    }

    private void validatePhoneNumber(
            Map<String, Object> contactPayload
    ) {

        if (contactPayload == null
                || !(contactPayload.get("phone_number")
                instanceof String phoneNumber)
                || phoneNumber.isBlank()) {

            throw new IllegalArgumentException(
                    "A valid phone_number is required to create a Kipps contact."
            );
        }
    }

    private void requireApiKey() {

        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "Kipps Developer API key is not configured."
            );
        }
    }
}