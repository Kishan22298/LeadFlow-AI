package ai.leadflow.api.integration.messaging;

import java.util.Map;

/**
 * Boundary between LeadFlow business logic and messaging providers.
 *
 * Implementations translate provider payloads into a neutral message
 * and convert a LeadFlow reply into the provider response contract.
 */
public interface MessagingProvider {

    String providerCode();

    InboundMessage parseInbound(Map<String, Object> payload);

    Map<String, Object> toFunctionResponse(ProviderReply reply);
}