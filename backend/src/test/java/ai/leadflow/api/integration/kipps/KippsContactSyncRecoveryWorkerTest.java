package ai.leadflow.api.integration.kipps;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.*;

class KippsContactSyncRecoveryWorkerTest {

    private static final String INSTITUTION_ID =
            "11111111-1111-4111-8111-111111111111";

    private KippsContactSyncStateStore stateStore;
    private KippsContactSyncService contactSyncService;
    private KippsContactSyncRecoveryWorker recoveryWorker;

    @BeforeEach
    void setUp() {
        stateStore = mock(KippsContactSyncStateStore.class);
        contactSyncService = mock(KippsContactSyncService.class);

        recoveryWorker = new KippsContactSyncRecoveryWorker(
                stateStore,
                contactSyncService,
                INSTITUTION_ID,
                20
        );
    }

    @Test
    void doesNothingWhenNoLeadsAreDue() {

        when(stateStore.findDueLeadIds(INSTITUTION_ID, 20))
                .thenReturn(List.of());

        recoveryWorker.recoverDueContactSyncs();

        verify(stateStore).findDueLeadIds(INSTITUTION_ID, 20);
        verifyNoInteractions(contactSyncService);
    }

    @Test
    void processesEveryDueLead() {

        when(stateStore.findDueLeadIds(INSTITUTION_ID, 20))
                .thenReturn(List.of("lead-1", "lead-2"));

        when(contactSyncService.syncLead(INSTITUTION_ID, "lead-1"))
                .thenReturn(new KippsContactSyncService.SyncResult(
                        "lead-1", "SYNCED", "contact-1", null
                ));

        when(contactSyncService.syncLead(INSTITUTION_ID, "lead-2"))
                .thenReturn(new KippsContactSyncService.SyncResult(
                        "lead-2", "SYNCED", "contact-2", null
                ));

        recoveryWorker.recoverDueContactSyncs();

        verify(contactSyncService).syncLead(INSTITUTION_ID, "lead-1");
        verify(contactSyncService).syncLead(INSTITUTION_ID, "lead-2");
    }

    @Test
    void continuesProcessingWhenOneLeadThrowsException() {

        when(stateStore.findDueLeadIds(INSTITUTION_ID, 20))
                .thenReturn(List.of("lead-1", "lead-2"));

        when(contactSyncService.syncLead(INSTITUTION_ID, "lead-1"))
                .thenThrow(new IllegalStateException("Test failure"));

        when(contactSyncService.syncLead(INSTITUTION_ID, "lead-2"))
                .thenReturn(new KippsContactSyncService.SyncResult(
                        "lead-2", "SYNCED", "contact-2", null
                ));

        assertDoesNotThrow(
                () -> recoveryWorker.recoverDueContactSyncs()
        );

        verify(contactSyncService).syncLead(INSTITUTION_ID, "lead-1");
        verify(contactSyncService).syncLead(INSTITUTION_ID, "lead-2");
    }
}
