package ai.leadflow.api.identity.admin;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public interface AdminUserRepository
        extends JpaRepository<AdminUser, String> {

    @Transactional(readOnly = true)
    Optional<AdminUser> findByInstitutionIdAndEmailIgnoreCase(
            String institutionId,
            String email
    );

    @Transactional(readOnly = true)
    long countByInstitutionId(String institutionId);
}