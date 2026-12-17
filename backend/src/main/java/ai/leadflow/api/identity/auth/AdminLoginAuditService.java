package ai.leadflow.api.identity.auth;

import ai.leadflow.api.identity.admin.AdminUser;
import ai.leadflow.api.identity.admin.AdminUserRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminLoginAuditService {

    private final AdminUserRepository adminUserRepository;
    private final String institutionId;

    public AdminLoginAuditService(
            AdminUserRepository adminUserRepository,
            @Value("${leadflow.institution.id}") String institutionId
    ) {
        this.adminUserRepository = adminUserRepository;
        this.institutionId = institutionId;
    }

    @Transactional
    public void recordSuccessfulLogin(String email) {

        AdminUser admin = adminUserRepository
                .findByInstitutionIdAndEmailIgnoreCase(
                        institutionId,
                        email
                )
                .orElseThrow(() -> new IllegalStateException(
                        "Authenticated administrator record was not found."
                ));

        admin.recordSuccessfulLogin();
    }
}