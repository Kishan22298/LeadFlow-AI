package ai.leadflow.api.integration.kipps;

public record KippsInboundResponse(
        String status,
        String reply,
        String requestId
) {
}