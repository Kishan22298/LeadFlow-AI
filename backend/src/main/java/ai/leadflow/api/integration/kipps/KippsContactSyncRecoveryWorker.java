package ai.leadflow.api.integration.kipps;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(
        prefix = "leadflow.integrations.kipps.contact-sync-recovery",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class KippsContactSyncRecoveryWorker {

    private static final Logger log =
            LoggerFactory.getLogger(KippsContactSyncRecoveryWorker.class);

    private final KippsContactSyncStateStore stateStore;
    private final KippsContactSyncService contactSyncService;
    private final String institutionId;
    private final int batchSize;

    public KippsContactSyncRecoveryWorker(
            KippsContactSyncStateStore stateStore,
            KippsContactSyncService contactSyncService,
            @Value("${leadflow.institution.id}") String institutionId,
            @Value("${leadflow.integrations.kipps.contact-sync-recovery.batch-size:20}")
            int batchSize
    ) {
        this.stateStore = stateStore;
        this.contactSyncService = contactSyncService;
        this.institutionId = institutionId;
        this.batchSize = Math.max(1, Math.min(batchSize, 100));
    }

    @Scheduled(
            fixedDelayString =
                    "${leadflow.integrations.kipps.contact-sync-recovery.poll-ms:5000}"
    )
    public void recoverDueContactSyncs() {

        List<String> dueLeadIds =
                stateStore.findDueLeadIds(institutionId, batchSize);

        if (dueLeadIds.isEmpty()) {
            return;
        }

        log.info(
                "Kipps contact sync recovery started. dueLeads={}",
                dueLeadIds.size()
        );

        int processed = 0;
        int failed = 0;

        for (String leadId : dueLeadIds) {

            try {

                KippsContactSyncService.SyncResult result =
                        contactSyncService.syncLead(
                                institutionId,
                                leadId
                        );

                if (result == null) {
                    failed++;

                    log.warn(
                            "Contact sync recovery returned no result. leadId={}",
                            leadId
                    );

                    continue;
                }

                processed++;

                if ("FAILED".equals(result.status())) {
                    failed++;

                    log.warn(
                            "Contact sync recovery attempt failed. "
                                    + "leadId={}, errorCode={}",
                            leadId,
                            result.errorCode()
                    );
                }

            } catch (RuntimeException exception) {

                failed++;

                log.error(
                        "Contact sync recovery invocation failed. "
                                + "leadId={}, errorType={}",
                        leadId,
                        exception.getClass().getSimpleName()
                );
            }
        }

        log.info(
                "Kipps contact sync recovery completed. "
                        + "dueLeads={}, processed={}, failed={}",
                dueLeadIds.size(),
                processed,
                failed
        );
    }
}
