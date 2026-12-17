package ai.leadflow.api.identity.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextRepository securityContextRepository;
    private final SecurityContextLogoutHandler logoutHandler;
    private final AdminLoginAuditService adminLoginAuditService;

    public AuthController(
            AuthenticationManager authenticationManager,
            SessionAuthenticationStrategy sessionAuthenticationStrategy,
            SecurityContextRepository securityContextRepository,
            AdminLoginAuditService adminLoginAuditService
    ) {
        this.authenticationManager = authenticationManager;
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
        this.securityContextRepository = securityContextRepository;
    this.adminLoginAuditService = adminLoginAuditService;
        this.logoutHandler = new SecurityContextLogoutHandler();
        this.logoutHandler.setSecurityContextRepository(
                securityContextRepository
        );
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @RequestBody LoginRequest loginRequest,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        if (loginRequest.email() == null
                || loginRequest.email().isBlank()
                || loginRequest.password() == null
                || loginRequest.password().isBlank()) {

            return ResponseEntity.badRequest().body(
                    new ErrorResponse("Email and password are required.")
            );
        }

        try {
            Authentication authentication =
                    authenticationManager.authenticate(
                            UsernamePasswordAuthenticationToken.unauthenticated(
                                    loginRequest.email().trim(),
                                    loginRequest.password()
                            )
                    );

        adminLoginAuditService.recordSuccessfulLogin(
            authentication.getName()
        );

            sessionAuthenticationStrategy.onAuthentication(
                    authentication,
                    request,
                    response
            );

            SecurityContext context =
                    SecurityContextHolder.createEmptyContext();

            context.setAuthentication(authentication);

            SecurityContextHolder.setContext(context);

            securityContextRepository.saveContext(
                    context,
                    request,
                    response
            );

            return ResponseEntity.ok(
                    toUserResponse(authentication)
            );

        } catch (AuthenticationException exception) {
            SecurityContextHolder.clearContext();

            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    new ErrorResponse("Invalid email or password.")
            );
        }
    }

    @GetMapping("/me")
    public UserResponse currentUser(Authentication authentication) {
        return toUserResponse(authentication);
    }

    @PostMapping("/logout")
    public ResponseEntity<LogoutResponse> logout(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication
    ) {
        logoutHandler.logout(request, response, authentication);

        return ResponseEntity.ok(
                new LogoutResponse(false)
        );
    }

    private UserResponse toUserResponse(Authentication authentication) {
        List<String> authorities = authentication.getAuthorities()
                .stream()
                .map(GrantedAuthority::getAuthority)
                .toList();

        return new UserResponse(
                authentication.getName(),
                authorities,
                true
        );
    }

    public record LoginRequest(
            String email,
            String password
    ) {
    }

    public record UserResponse(
            String email,
            List<String> authorities,
            boolean authenticated
    ) {
    }

    public record LogoutResponse(
            boolean authenticated
    ) {
    }

    public record ErrorResponse(
            String message
    ) {
    }
}
