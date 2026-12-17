package ai.leadflow.api.identity.admin;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class InstitutionAdminUserDetailsService
        implements UserDetailsService {

    private final AdminUserRepository adminUserRepository;
    private final String institutionId;

    public InstitutionAdminUserDetailsService(
            AdminUserRepository adminUserRepository,
            @Value("${leadflow.institution.id}") String institutionId
    ) {
        this.adminUserRepository = adminUserRepository;
        this.institutionId = institutionId;
    }

    @Override
    public UserDetails loadUserByUsername(String username)
            throws UsernameNotFoundException {

        if (username == null || username.isBlank()) {
            throw new UsernameNotFoundException(
                    "Invalid email or password."
            );
        }

        String normalizedEmail = username.trim();

        AdminUser admin = adminUserRepository
                .findByInstitutionIdAndEmailIgnoreCase(
                        institutionId,
                        normalizedEmail
                )
                .orElseThrow(() -> new UsernameNotFoundException(
                        "Invalid email or password."
                ));

        return User.withUsername(admin.getEmail())
                .password(admin.getPasswordHash())
                .roles(admin.getRole())
                .disabled(!admin.isActive())
                .build();
    }
}