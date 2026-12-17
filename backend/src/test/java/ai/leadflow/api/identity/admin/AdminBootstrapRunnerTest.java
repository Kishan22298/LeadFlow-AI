package ai.leadflow.api.identity.admin;

import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminBootstrapRunnerTest {

    private static final String INSTITUTION_ID =
            "11111111-1111-4111-8111-111111111111";

    private static final String EMAIL = "admin@example.test";

    private static final String PASSWORD =
            "SecureTestPassword2026!";

    private final AdminUserRepository repository =
            mock(AdminUserRepository.class);

    private final PasswordEncoder passwordEncoder =
            new BCryptPasswordEncoder(4);

    @Test
    void createsAdminWithBcryptHashedPassword() throws Exception {

        when(repository.countByInstitutionId(INSTITUTION_ID))
                .thenReturn(0L);

        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                repository,
                passwordEncoder,
                INSTITUTION_ID,
                EMAIL,
                PASSWORD,
                "LeadFlow Admin"
        );

        runner.run(mock(ApplicationArguments.class));

        var captor =
                org.mockito.ArgumentCaptor.forClass(AdminUser.class);

        verify(repository).saveAndFlush(captor.capture());

        AdminUser savedAdmin = captor.getValue();

        assertEquals(EMAIL, savedAdmin.getEmail());
        assertEquals(INSTITUTION_ID, savedAdmin.getInstitutionId());
        assertEquals("LeadFlow Admin", savedAdmin.getFullName());
        assertEquals("ADMIN", savedAdmin.getRole());
        assertEquals("ACTIVE", savedAdmin.getStatus());

        assertNotEquals(PASSWORD, savedAdmin.getPasswordHash());

        assertTrue(
                passwordEncoder.matches(
                        PASSWORD,
                        savedAdmin.getPasswordHash()
                )
        );
    }

    @Test
    void doesNotCreateAnotherAdminWhenOneAlreadyExists()
            throws Exception {

        when(repository.countByInstitutionId(INSTITUTION_ID))
                .thenReturn(1L);

        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                repository,
                passwordEncoder,
                INSTITUTION_ID,
                "",
                "",
                ""
        );

        assertDoesNotThrow(
                () -> runner.run(mock(ApplicationArguments.class))
        );

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsWeakPassword() {

        when(repository.countByInstitutionId(INSTITUTION_ID))
                .thenReturn(0L);

        AdminBootstrapRunner runner = new AdminBootstrapRunner(
                repository,
                passwordEncoder,
                INSTITUTION_ID,
                EMAIL,
                "short",
                "LeadFlow Admin"
        );

        assertThrows(
                IllegalStateException.class,
                () -> runner.run(mock(ApplicationArguments.class))
        );

        verify(repository, never()).saveAndFlush(any());
    }
}