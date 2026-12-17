package ai.leadflow.api.lead;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class LeadService {

    private final LeadCreationTransaction leadCreationTransaction;
    private final LeadRepository leadRepository;
    private final PhoneNumberNormalizer phoneNumberNormalizer;

    public LeadService(
            LeadCreationTransaction leadCreationTransaction,
            LeadRepository leadRepository,
            PhoneNumberNormalizer phoneNumberNormalizer
    ) {
        this.leadCreationTransaction = leadCreationTransaction;
        this.leadRepository = leadRepository;
        this.phoneNumberNormalizer = phoneNumberNormalizer;
    }

    public Lead createLead(
            String institutionId,
            LeadCreationCommand command
    ) {
        try {
            return leadCreationTransaction.createLead(
                    institutionId,
                    command
            );
        } catch (DataIntegrityViolationException exception) {

            // The failed transactional operation has rolled back.
            // Check whether a concurrent request created this lead.

            String normalizedPhone =
                    phoneNumberNormalizer.normalizeToE164(
                            command.phoneNumber()
                    );

            return leadRepository
                    .findByInstitutionIdAndActivePhoneE164AndDeletedAtIsNull(
                            institutionId,
                            normalizedPhone
                    )
                    .orElseThrow(() -> exception);
        }
    }

    @Transactional(readOnly = true)
    public Optional<Lead> findLead(
            String institutionId,
            String leadId
    ) {
        return leadRepository.findByIdAndInstitutionIdAndDeletedAtIsNull(
                leadId,
                institutionId
        );
    }
}