package ai.leadflow.api.integration.messaging;

/**
 * Provider-neutral response prepared by LeadFlow.
 */
public record ProviderReply(
        String status,
        String text,
        String requestId
) {
}