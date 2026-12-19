package ai.leadflow.api.integration.kipps;

import ai.leadflow.api.lead.Lead;
import ai.leadflow.api.lead.LeadService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class KippsContactSyncServiceTest {

    private static final String INSTITUTION_ID =
            "11111111-1111-4111-8111-111111111111";

    private static final String LEAD_ID =
            "22222222-2222-4222-8222-222222222222";

    private static final String PHONE = "+919876543210";

    private static final String CONTACT_ID =
            "33333333-3333-4333-8333-333333333333";

    private KippsContactsClient contactsClient;
    private KippsContactMapper contactMapper;
    private KippsContactSyncStateStore stateStore;
    private LeadService leadService;
    private KippsContactSyncService syncService;

    private Lead lead;

    private final Map<String, Object> payload = Map.of(
            "phone_number", PHONE,
            "first_name", "Kishan",
            "source", "WHATSAPP"
    );

    @BeforeEach
    void setUp() {

        contactsClient = mock(KippsContactsClient.class);
        contactMapper = mock(KippsContactMapper.class);
        stateStore = mock(KippsContactSyncStateStore.class);
        leadService = mock(LeadService.class);

        syncService = new KippsContactSyncService(
                contactsClient,
                contactMapper,
                stateStore,
                leadService
        );

        lead = mock(Lead.class);

        when(lead.getPhoneE164()).thenReturn(PHONE);
        when(lead.getRetentionStatus()).thenReturn("ACTIVE");

        when(leadService.findLead(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.of(lead));

        when(contactMapper.toContactPayload(lead))
                .thenReturn(payload);

        when(stateStore.markPending(INSTITUTION_ID, LEAD_ID))
                .thenReturn(true);

        when(stateStore.claimAttempt(INSTITUTION_ID, LEAD_ID))
        .thenReturn(true);
    }

    @Test
    void createsNewContactWhenNoMatchingContactExists() {

        when(stateStore.find(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.empty());

        when(contactsClient.findContactIdByPhone(PHONE))
                .thenReturn(Optional.empty());

        when(contactsClient.createContact(payload))
                .thenReturn(Map.of("id", CONTACT_ID));

        var result = syncService.syncLead(
                INSTITUTION_ID,
                LEAD_ID
        );

        assertEquals("SYNCED", result.status());
        assertEquals(CONTACT_ID, result.externalContactId());
        assertNull(result.errorCode());

        verify(contactsClient).findContactIdByPhone(PHONE);
        verify(contactsClient).createContact(payload);

        verify(stateStore).markSynced(
                INSTITUTION_ID,
                LEAD_ID,
                CONTACT_ID
        );
    }

    @Test
    void updatesExistingContactUsingStoredExternalId() {

        when(stateStore.find(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.of(
                        new KippsContactSyncStateStore.ContactSyncState(
                                CONTACT_ID,
                                "PENDING",
                                null,
                                null
                        )
                ));

        var result = syncService.syncLead(
                INSTITUTION_ID,
                LEAD_ID
        );

        assertEquals("SYNCED", result.status());
        assertEquals(CONTACT_ID, result.externalContactId());

        verify(contactsClient).updateContact(
                CONTACT_ID,
                payload
        );

        verify(contactsClient, never())
                .createContact(any());

        verify(contactsClient, never())
                .findContactIdByPhone(any());

        verify(stateStore).markSynced(
                INSTITUTION_ID,
                LEAD_ID,
                CONTACT_ID
        );
        verify(stateStore).claimAttempt(INSTITUTION_ID, LEAD_ID);

verify(stateStore, never())
        .markPending(INSTITUTION_ID, LEAD_ID);
    }

    @Test
    void updatesContactFoundByPhoneInsteadOfCreatingDuplicate() {

        when(stateStore.find(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.empty());

        when(contactsClient.findContactIdByPhone(PHONE))
                .thenReturn(Optional.of(CONTACT_ID));

        var result = syncService.syncLead(
                INSTITUTION_ID,
                LEAD_ID
        );

        assertEquals("SYNCED", result.status());
        assertEquals(CONTACT_ID, result.externalContactId());

        verify(contactsClient).updateContact(
                CONTACT_ID,
                payload
        );

        verify(contactsClient, never())
                .createContact(any());
    }

    @Test
    void resolvesExternalIdWhenCreateResponseDoesNotContainId() {

        when(stateStore.find(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.empty());

        when(contactsClient.findContactIdByPhone(PHONE))
                .thenReturn(
                        Optional.empty(),
                        Optional.of(CONTACT_ID)
                );

        when(contactsClient.createContact(payload))
                .thenReturn(Map.of("phone_number", PHONE));

        var result = syncService.syncLead(
                INSTITUTION_ID,
                LEAD_ID
        );

        assertEquals("SYNCED", result.status());
        assertEquals(CONTACT_ID, result.externalContactId());

        verify(contactsClient, times(2))
                .findContactIdByPhone(PHONE);
    }

    @Test
    void recordsAuthenticationFailureWithoutExposingResponseBody() {

        when(stateStore.find(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.empty());

        HttpClientErrorException unauthorized =
                HttpClientErrorException.create(
                        HttpStatus.UNAUTHORIZED,
                        "Unauthorized",
                        HttpHeaders.EMPTY,
                        "sensitive response".getBytes(StandardCharsets.UTF_8),
                        StandardCharsets.UTF_8
                );

        when(contactsClient.findContactIdByPhone(PHONE))
                .thenThrow(unauthorized);

        var result = syncService.syncLead(
                INSTITUTION_ID,
                LEAD_ID
        );

        assertEquals("FAILED", result.status());
        assertEquals("KIPPS_HTTP_401", result.errorCode());
        assertNull(result.externalContactId());

        verify(stateStore).markFailed(
        INSTITUTION_ID,
        LEAD_ID,
        "KIPPS_HTTP_401",
        false
        );
    }

    @Test
    void doesNotSynchronizeDisabledContact() {

        when(stateStore.find(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.of(
                        new KippsContactSyncStateStore.ContactSyncState(
                                CONTACT_ID,
                                "DISABLED",
                                null,
                                null
                        )
                ));

        var result = syncService.syncLead(
                INSTITUTION_ID,
                LEAD_ID
        );

        assertEquals("DISABLED", result.status());
        assertEquals(CONTACT_ID, result.externalContactId());

        verify(stateStore, never())
                .markPending(any(), any());

        verifyNoInteractions(
                contactsClient,
                contactMapper,
                leadService
        );
    }

    @Test
    void skipsLeadWithRestrictedRetentionStatus() {

        when(stateStore.find(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.empty());

        when(lead.getRetentionStatus())
                .thenReturn("RESTRICTED");

        var result = syncService.syncLead(
                INSTITUTION_ID,
                LEAD_ID
        );

        assertEquals("SKIPPED", result.status());
        assertEquals(
                "LEAD_RETENTION_RESTRICTED",
                result.errorCode()
        );

        verify(stateStore, never())
                .markPending(any(), any());

        verifyNoInteractions(contactsClient, contactMapper);
    }

    @Test
    void failsWhenLeadDoesNotExist() {

        when(stateStore.find(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.empty());

        when(leadService.findLead(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.empty());

        assertThrows(
                IllegalArgumentException.class,
                () -> syncService.syncLead(
                        INSTITUTION_ID,
                        LEAD_ID
                )
        );

        verify(stateStore, never())
                .markPending(any(), any());

        verifyNoInteractions(contactsClient, contactMapper);
    }

    @Test
    void rejectsMissingIdentifiers() {

        assertThrows(
                IllegalArgumentException.class,
                () -> syncService.syncLead(
                        INSTITUTION_ID,
                        " "
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> syncService.syncLead(
                        null,
                        LEAD_ID
                )
        );

        verifyNoInteractions(
                stateStore,
                contactsClient,
                contactMapper,
                leadService
        );
    }

        @Test
    void schedulesRetryForTransientServerError() {

        when(stateStore.find(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.empty());

        HttpServerErrorException serverError =
                HttpServerErrorException.create(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Service Unavailable",
                        HttpHeaders.EMPTY,
                        "temporary server failure".getBytes(StandardCharsets.UTF_8),
                        StandardCharsets.UTF_8
                );

        when(contactsClient.findContactIdByPhone(PHONE))
                .thenThrow(serverError);

        var result = syncService.syncLead(
                INSTITUTION_ID,
                LEAD_ID
        );

        assertEquals("FAILED", result.status());
        assertEquals("KIPPS_HTTP_503", result.errorCode());

        verify(stateStore).claimAttempt(
                INSTITUTION_ID,
                LEAD_ID
        );

        verify(stateStore).markFailed(
                INSTITUTION_ID,
                LEAD_ID,
                "KIPPS_HTTP_503",
                true
        );
    }

    @Test
    void doesNotCallKippsWhenAttemptCannotBeClaimed() {

        when(stateStore.find(INSTITUTION_ID, LEAD_ID))
                .thenReturn(Optional.empty());

        when(stateStore.claimAttempt(INSTITUTION_ID, LEAD_ID))
                .thenReturn(false);

        var result = syncService.syncLead(
                INSTITUTION_ID,
                LEAD_ID
        );

        assertEquals("NOT_CLAIMED", result.status());
        assertEquals(
                "SYNC_NOT_DUE_OR_ALREADY_CLAIMED",
                result.errorCode()
        );

        verify(stateStore).claimAttempt(
                INSTITUTION_ID,
                LEAD_ID
        );

        verifyNoInteractions(contactsClient);
        verifyNoInteractions(contactMapper);

        verify(stateStore, never()).markSynced(
                any(),
                any(),
                any()
        );
    }
}