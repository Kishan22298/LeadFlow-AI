package ai.leadflow.api.identity.auth;

import ai.leadflow.api.identity.admin.AdminUser;
import ai.leadflow.api.identity.admin.AdminUserRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AdminUserRepository adminUserRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Value("${leadflow.institution.id}")
    private String institutionId;

    private String adminId;
    private String email;
    private String password;

    @BeforeEach
    void setUp() {

        adminId = UUID.randomUUID().toString();

        email = "auth-test-" + UUID.randomUUID()
                + "@example.test";

        password = "TestAdminPassword!2026";

        AdminUser admin = new AdminUser(
                adminId,
                institutionId,
                email,
                passwordEncoder.encode(password),
                "Authentication Test Admin"
        );

        adminUserRepository.saveAndFlush(admin);
    }

    @AfterEach
    void cleanUp() {

        if (adminId != null) {
            adminUserRepository.deleteById(adminId);
            adminUserRepository.flush();
        }
    }

    @Test
    void returnsCsrfToken() throws Exception {

        mockMvc.perform(
                get("/api/v1/auth/csrf")
                        .accept(MediaType.APPLICATION_JSON)
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName")
                        .value("X-CSRF-TOKEN"))
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void rejectsLoginWithoutCsrfToken() throws Exception {

        mockMvc.perform(
                post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequestBody())
        ).andExpect(status().isForbidden());
    }

    @Test
    void logsInWithValidCredentialsAndCreatesSession()
            throws Exception {

        MvcResult result = mockMvc.perform(
                post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequestBody())
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.authorities[0]")
                        .value("ROLE_ADMIN"))
                .andReturn();

        MockHttpSession session =
                (MockHttpSession) result.getRequest()
                        .getSession(false);

        assertNotNull(session, "Login must create a session.");
        assertFalse(session.isInvalid());

        mockMvc.perform(
                get("/api/v1/auth/me")
                        .session(session)
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.authorities[0]")
                        .value("ROLE_ADMIN"));
    }

    @Test
    void rejectsInvalidPassword() throws Exception {

        String invalidRequest = """
                {
                    "email": "%s",
                    "password": "WrongPassword!2026"
                }
                """.formatted(email);

        mockMvc.perform(
                post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidRequest)
        )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message")
                        .value("Invalid email or password."));
    }

    @Test
    void rejectsUnauthenticatedCurrentUserRequest()
            throws Exception {

        mockMvc.perform(
                get("/api/v1/auth/me")
        ).andExpect(status().isUnauthorized());
    }

    @Test
    void logsOutAndInvalidatesSession() throws Exception {

        MvcResult loginResult = mockMvc.perform(
                post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequestBody())
        ).andExpect(status().isOk()).andReturn();

        MockHttpSession session =
                (MockHttpSession) loginResult.getRequest()
                        .getSession(false);

        assertNotNull(session);

        mockMvc.perform(
                post("/api/v1/auth/logout")
                        .session(session)
                        .with(csrf())
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false));

        assertTrue(
                session.isInvalid(),
                "Logout must invalidate the existing session."
        );

        mockMvc.perform(
                get("/api/v1/auth/me")
        ).andExpect(status().isUnauthorized());
    }

        @Test
        void recordsSuccessfulLoginTimestamp() throws Exception {

        AdminUser beforeLogin = adminUserRepository
                .findById(adminId)
                .orElseThrow();

        assertNull(
                beforeLogin.getLastLoginAt(),
                "Last login timestamp should initially be null."
        );

        mockMvc.perform(
                post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginRequestBody())
        ).andExpect(status().isOk());

        AdminUser afterLogin = adminUserRepository
                .findById(adminId)
                .orElseThrow();

        assertNotNull(
                afterLogin.getLastLoginAt(),
                "Successful login must update last_login_at."
        );
        }

    private String loginRequestBody() {

        return """
                {
                    "email": "%s",
                    "password": "%s"
                }
                """.formatted(email, password);
    }
}