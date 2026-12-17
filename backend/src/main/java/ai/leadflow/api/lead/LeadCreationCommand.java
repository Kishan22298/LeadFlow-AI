package ai.leadflow.api.lead;

public record LeadCreationCommand(
        String phoneNumber,
        String firstName,
        String lastName,
        String email,
        String preferredLanguage,
        String source
) {
}