package ai.leadflow.api.integration.kipps;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@ConditionalOnProperty(
        prefix = "leadflow.integrations.kipps.worker",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class KippsInboundEventWorker {

    private static final Logger log =
            LoggerFactory.getLogger(KippsInboundEventWorker.class);

    private final KippsInboundEventStore eventStore;
    private final KippsInboundMessageProcessor messageProcessor;
    private final KippsContactSyncService contactSyncService;
    private final String institutionId;
    private final long processingDelayMs;

    public KippsInboundEventWorker(
            KippsInboundEventStore eventStore,
            KippsInboundMessageProcessor messageProcessor,
            KippsContactSyncService contactSyncService,
            @Value("${leadflow.institution.id}") String institutionId,
            @Value("${leadflow.integrations.kipps.processing-delay-ms:0}")
            long processingDelayMs
    ) {
        this.eventStore = eventStore;
        this.messageProcessor = messageProcessor;
        this.contactSyncService = contactSyncService;
        this.institutionId = institutionId;
        this.processingDelayMs = Math.max(0, processingDelayMs);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void recoverUnfinishedEvents() {

        int recovered =
                eventStore.recoverProcessingEvents(institutionId);

        log.info(
                "Kipps recovery completed. recoveredEvents={}",
                recovered
        );
    }

    @Scheduled(
            fixedDelayString =
                    "${leadflow.integrations.kipps.worker-poll-ms:500}"
    )
    public void processNextEvent() {

        Optional<KippsInboundEventStore.QueuedInboundEvent> claimed =
                eventStore.claimNext(institutionId);

        if (claimed.isEmpty()) {
            return;
        }

        KippsInboundEventStore.QueuedInboundEvent event =
                claimed.get();

        try {

            // Retain configurable delay for P0-04 recovery testing.
            if (processingDelayMs > 0) {
                Thread.sleep(processingDelayMs);
            }

            // SAVE runs in its own transaction.
            // This call returns only after that transaction commits.
            String leadId = messageProcessor.process(event);

            log.info(
                    "Kipps inbound event processed successfully. eventId={}",
                    event.id()
            );

            // Contact synchronization happens AFTER SAVE commits.
            // Its failure must not fail the already-processed inbound event.
            try {

                KippsContactSyncService.SyncResult syncResult =
                        contactSyncService.syncLead(
                                institutionId,
                                leadId
                        );

                if (syncResult == null) {

                    log.warn(
                            "Kipps contact sync returned no result. eventId={}",
                            event.id()
                    );

                } else if ("FAILED".equals(syncResult.status())) {

                    log.warn(
                            "Kipps contact sync failed independently. "
                                    + "eventId={}, errorCode={}",
                            event.id(),
                            syncResult.errorCode()
                    );

                } else {

                    log.info(
                            "Kipps contact sync completed. "
                                    + "eventId={}, leadId={}, status={}",
                            event.id(),
                            leadId,
                            syncResult.status()
                    );
                }

            } catch (RuntimeException syncException) {

                // SAVE has committed. Never mark this event FAILED here.
                log.error(
                        "Kipps contact sync invocation failed after SAVE "
                                + "committed. eventId={}, errorType={}",
                        event.id(),
                        syncException.getClass().getSimpleName()
                );
            }

        } catch (
                KippsInboundMessageProcessor.MissingSenderIdentityException
                exception
        ) {

            eventStore.markFailed(
                    event.id(),
                    "SENDER_IDENTITY_MISSING"
            );

            log.warn(
                    "Kipps event requires sender identity. eventId={}",
                    event.id()
            );

        } catch (InterruptedException exception) {

            Thread.currentThread().interrupt();

            // Startup recovery will requeue this PROCESSING event.
            log.warn(
                    "Kipps event processing interrupted. eventId={}",
                    event.id()
            );

        } catch (RuntimeException exception) {

            // This handler is for failures in the inbound SAVE workflow.
            eventStore.markFailed(
                    event.id(),
                    "PROCESSING_ERROR"
            );

            log.error(
                    "Kipps event processing failed. eventId={}",
                    event.id(),
                    exception
            );
        }
    }
}