package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.lead.Lead;
import ai.leadflow.api.lead.LeadService;

import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;
import java.util.Optional;

@Service
public class KippsContactSyncService {

    private static final String SYNCED = "SYNCED";
    private static final String FAILED = "FAILED";
    private static final String DISABLED = "DISABLED";
    private static final String SKIPPED = "SKIPPED";
    private static final String NOT_CLAIMED = "NOT_CLAIMED";

    private static final int LOCK_STRIPES = 64;

    private final KippsContactsClient contactsClient;
    private final KippsContactMapper contactMapper;
    private final KippsContactSyncStateStore stateStore;
    private final LeadService leadService;

    private final Object[] syncLocks = new Object[LOCK_STRIPES];

    public KippsContactSyncService(
            KippsContactsClient contactsClient,
            KippsContactMapper contactMapper,
            KippsContactSyncStateStore stateStore,
            LeadService leadService
    ) {
        this.contactsClient = contactsClient;
        this.contactMapper = contactMapper;
        this.stateStore = stateStore;
        this.leadService = leadService;

        for (int i = 0; i < LOCK_STRIPES; i++) {
            syncLocks[i] = new Object();
        }
    }

    /**
     * Synchronizes one LeadFlow lead with Kipps Contacts.
     *
     * LeadFlow remains the source of truth.
     * Network calls are deliberately not wrapped in a database transaction.
     */
    public SyncResult syncLead(
            String institutionId,
            String leadId
    ) {

        validateIdentifiers(institutionId, leadId);

        int lockIndex = Math.floorMod(
                (institutionId + ":" + leadId).hashCode(),
                LOCK_STRIPES
        );

        synchronized (syncLocks[lockIndex]) {
            return syncLeadLocked(institutionId, leadId);
        }
    }

    private SyncResult syncLeadLocked(
            String institutionId,
            String leadId
    ) {

        Optional<KippsContactSyncStateStore.ContactSyncState> existingState =
                stateStore.find(institutionId, leadId);

        String existingContactId = existingState
                .map(KippsContactSyncStateStore.ContactSyncState::externalContactId)
                .orElse(null);

        if (existingState
                .map(state -> DISABLED.equals(state.syncStatus()))
                .orElse(false)) {

            return new SyncResult(
                    leadId,
                    DISABLED,
                    existingContactId,
                    null
            );
        }

        Optional<Lead> optionalLead =
                leadService.findLead(institutionId, leadId);

        if (optionalLead.isEmpty()) {
            throw new IllegalArgumentException(
                    "Lead was not found for contact synchronization."
            );
        }

        Lead lead = optionalLead.get();

        if (!"ACTIVE".equalsIgnoreCase(lead.getRetentionStatus())) {
            return new SyncResult(
                    leadId,
                    SKIPPED,
                    existingContactId,
                    "LEAD_RETENTION_RESTRICTED"
            );
        }

        /*
         * Normally, the inbound processor creates the pending state
         * inside the SAVE transaction before calling this service.
         *
         * This fallback supports direct service invocations where
         * no synchronization state has been created yet.
         *
         * Do not reset an existing state here: that would reset
         * the retry counter and bypass the configured backoff.
         */
        if (existingState.isEmpty()) {

            if (!stateStore.markPending(institutionId, leadId)) {

                return new SyncResult(
                        leadId,
                        DISABLED,
                        null,
                        null
                );
            }
        }

        /*
         * Only the worker that successfully claims the attempt
         * is allowed to make the external Kipps API request.
         */
        if (!stateStore.claimAttempt(institutionId, leadId)) {

            String currentContactId = stateStore
                    .find(institutionId, leadId)
                    .map(KippsContactSyncStateStore.ContactSyncState::externalContactId)
                    .orElse(existingContactId);

            return new SyncResult(
                    leadId,
                    NOT_CLAIMED,
                    currentContactId,
                    "SYNC_NOT_DUE_OR_ALREADY_CLAIMED"
            );
        }

        try {

            Map<String, Object> payload =
                    contactMapper.toContactPayload(lead);

            String phoneNumber = lead.getPhoneE164();

            String externalContactId = existingContactId;

            if (externalContactId != null
                    && !externalContactId.isBlank()) {

                // Known contact: update directly using its persisted UUID.
                contactsClient.updateContact(
                        externalContactId,
                        payload
                );

            } else {

                // Unknown contact: search before attempting creation.
                Optional<String> matchingContact =
                        contactsClient.findContactIdByPhone(phoneNumber);

                if (matchingContact.isPresent()) {

                    externalContactId = matchingContact.get();

                    contactsClient.updateContact(
                            externalContactId,
                            payload
                    );

                } else {

                    // Create only when exact phone lookup found no match.
                    Map<String, Object> created =
                            contactsClient.createContact(payload);

                    // The documented create response does not guarantee an ID.
                    Object returnedId = created.get("id");

                    if (returnedId instanceof String id && !id.isBlank()) {
                        externalContactId = id;
                    } else {
                        // Resolve the external UUID using the contact's phone.
                        externalContactId = contactsClient
                                .findContactIdByPhone(phoneNumber)
                                .orElseThrow(() ->
                                        new IllegalStateException(
                                                "Kipps contact was created, "
                                                        + "but its external ID "
                                                        + "could not be resolved."
                                        )
                                );
                    }
                }
            }

            stateStore.markSynced(
                    institutionId,
                    leadId,
                    externalContactId
            );

            return new SyncResult(
                    leadId,
                    SYNCED,
                    externalContactId,
                    null
            );

        } catch (RestClientResponseException exception) {

            int statusCode = exception.getStatusCode().value();

            boolean retryable = isRetryableHttpStatus(statusCode);

            return markFailure(
                    institutionId,
                    leadId,
                    existingContactId,
                    "KIPPS_HTTP_" + statusCode,
                    retryable
            );

        } catch (ResourceAccessException exception) {

            return markFailure(
                    institutionId,
                    leadId,
                    existingContactId,
                    "KIPPS_UNAVAILABLE",
                    true
            );

        } catch (RuntimeException exception) {

            String errorCode = exception instanceof IllegalArgumentException
                    ? "INVALID_CONTACT_DATA"
                    : "SYNC_PROCESSING_ERROR";

            boolean retryable =
                    !(exception instanceof IllegalArgumentException);

            return markFailure(
                    institutionId,
                    leadId,
                    existingContactId,
                    errorCode,
                    retryable
            );
        }
    }

    /**
     * Retry network/server failures and selected transient HTTP responses.
     * Authentication, authorization, validation and other permanent
     * client errors are not automatically retried.
     */
    private boolean isRetryableHttpStatus(int statusCode) {

        return statusCode == 408
                || statusCode == 425
                || statusCode == 429
                || (statusCode >= 500 && statusCode < 600);
    }

    private SyncResult markFailure(
            String institutionId,
            String leadId,
            String externalContactId,
            String errorCode,
            boolean retryable
    ) {

        stateStore.markFailed(
                institutionId,
                leadId,
                errorCode,
                retryable
        );

        return new SyncResult(
                leadId,
                FAILED,
                externalContactId,
                errorCode
        );
    }

    private void validateIdentifiers(
            String institutionId,
            String leadId
    ) {
        if (institutionId == null || institutionId.isBlank()
                || leadId == null || leadId.isBlank()) {

            throw new IllegalArgumentException(
                    "Institution ID and lead ID are required."
            );
        }
    }

    public record SyncResult(
            String leadId,
            String status,
            String externalContactId,
            String errorCode
    ) {}
}