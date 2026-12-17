package ai.leadflow.api.identity.admin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Component
@ConditionalOnProperty(
        name = "leadflow.admin.bootstrap.enabled",
        havingValue = "true"
)
public class AdminBootstrapRunner implements ApplicationRunner {

    private static final Logger log =
            LoggerFactory.getLogger(AdminBootstrapRunner.class);

    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}$",
            Pattern.CASE_INSENSITIVE
    );

    private final AdminUserRepository adminUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final String institutionId;
    private final String email;
    private final String password;
    private final String fullName;

    public AdminBootstrapRunner(
            AdminUserRepository adminUserRepository,
            PasswordEncoder passwordEncoder,
            @Value("${leadflow.institution.id}") String institutionId,
            @Value("${LEADFLOW_ADMIN_EMAIL:}") String email,
            @Value("${LEADFLOW_ADMIN_PASSWORD:}") String password,
            @Value("${LEADFLOW_ADMIN_FULL_NAME:}") String fullName
    ) {
        this.adminUserRepository = adminUserRepository;
        this.passwordEncoder = passwordEncoder;
        this.institutionId = institutionId;
        this.email = email;
        this.password = password;
        this.fullName = fullName;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {

        if (adminUserRepository.countByInstitutionId(institutionId) > 0) {
            log.info("Admin bootstrap skipped: an account already exists.");
            return;
        }

        validateConfiguration();

        AdminUser admin = new AdminUser(
                UUID.randomUUID().toString(),
                institutionId,
                email.trim().toLowerCase(Locale.ROOT),
                passwordEncoder.encode(password),
                fullName.trim()
        );

        adminUserRepository.saveAndFlush(admin);

        log.info("Initial administrator account created successfully.");
    }

    private void validateConfiguration() {

        if (institutionId == null || institutionId.isBlank()) {
            throw new IllegalStateException(
                    "Institution ID is required for admin bootstrap."
            );
        }

        if (email == null
                || email.isBlank()
                || email.trim().length() > 254
                || !EMAIL_PATTERN.matcher(email.trim()).matches()) {
            throw new IllegalStateException(
                    "A valid LEADFLOW_ADMIN_EMAIL is required."
            );
        }

        if (password == null || password.isBlank()) {
            throw new IllegalStateException(
                    "LEADFLOW_ADMIN_PASSWORD is required."
            );
        }

        int passwordBytes =
                password.getBytes(StandardCharsets.UTF_8).length;

        if (passwordBytes < 12 || passwordBytes > 72) {
            throw new IllegalStateException(
                    "Admin password must contain 12 to 72 UTF-8 bytes."
            );
        }

        if (fullName == null
                || fullName.isBlank()
                || fullName.trim().length() > 160) {
            throw new IllegalStateException(
                    "A valid LEADFLOW_ADMIN_FULL_NAME is required."
            );
        }
    }
}