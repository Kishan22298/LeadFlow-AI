package ai.leadflow.api.lead;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public interface LeadRepository extends JpaRepository<Lead, String> {

    @Transactional(readOnly = true)
    Optional<Lead> findByInstitutionIdAndActivePhoneE164AndDeletedAtIsNull(
            String institutionId,
            String activePhoneE164
    );

    boolean existsByInstitutionIdAndActivePhoneE164AndDeletedAtIsNull(
            String institutionId,
            String activePhoneE164
    );

    @Transactional(readOnly = true)
    Optional<Lead> findByIdAndInstitutionIdAndDeletedAtIsNull(
            String id,
            String institutionId
        );

}