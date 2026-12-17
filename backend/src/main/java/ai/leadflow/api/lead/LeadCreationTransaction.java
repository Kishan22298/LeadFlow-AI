package ai.leadflow.api.lead;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

@Service
public class LeadCreationTransaction {

    private final LeadRepository leadRepository;
    private final PhoneNumberNormalizer phoneNumberNormalizer;

    public LeadCreationTransaction(
            LeadRepository leadRepository,
            PhoneNumberNormalizer phoneNumberNormalizer
    ) {
        this.leadRepository = leadRepository;
        this.phoneNumberNormalizer = phoneNumberNormalizer;
    }

    @Transactional
    public Lead createLead(
            String institutionId,
            LeadCreationCommand command
    ) {
        validateCommand(institutionId, command);

        String normalizedPhone =
                phoneNumberNormalizer.normalizeToE164(
                        command.phoneNumber()
                );

        Optional<Lead> existing =
                leadRepository
                        .findByInstitutionIdAndActivePhoneE164AndDeletedAtIsNull(
                                institutionId,
                                normalizedPhone
                        );

        if (existing.isPresent()) {
            return existing.get();
        }

        Lead lead = new Lead();

        lead.setId(UUID.randomUUID().toString());
        lead.setInstitutionId(institutionId);
        lead.setPhoneE164(normalizedPhone);
        lead.setActivePhoneE164(normalizedPhone);
        lead.setFirstName(command.firstName().trim());
        lead.setLastName(normalizeOptional(command.lastName()));
        lead.setEmail(normalizeOptional(command.email()));
        lead.setPreferredLanguage(
                normalizeOptional(command.preferredLanguage())
        );

        String source = normalizeOptional(command.source());

        lead.setSource(source != null ? source : "OTHER");
        lead.setLeadStatus("NEW");
        lead.setRetentionStatus("ACTIVE");
        lead.setLeadScore(BigDecimal.ZERO);

        return leadRepository.saveAndFlush(lead);
    }

    private void validateCommand(
            String institutionId,
            LeadCreationCommand command
    ) {
        if (institutionId == null || institutionId.isBlank()) {
            throw new IllegalArgumentException(
                    "Institution ID is required."
            );
        }

        if (command == null) {
            throw new IllegalArgumentException(
                    "Lead creation details are required."
            );
        }

        if (command.firstName() == null
                || command.firstName().isBlank()) {
            throw new IllegalArgumentException(
                    "First name is required."
            );
        }

        if (command.firstName().trim().length() > 100) {
            throw new IllegalArgumentException(
                    "First name cannot exceed 100 characters."
            );
        }

        checkLength(command.lastName(), 100, "Last name");
        checkLength(command.email(), 254, "Email");
        checkLength(
                command.preferredLanguage(),
                40,
                "Preferred language"
        );
        checkLength(command.source(), 40, "Source");
    }

    private void checkLength(
            String value,
            int maxLength,
            String fieldName
    ) {
        if (value != null && value.trim().length() > maxLength) {
            throw new IllegalArgumentException(
                    fieldName + " cannot exceed "
                            + maxLength + " characters."
            );
        }
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return value.trim();
    }
}