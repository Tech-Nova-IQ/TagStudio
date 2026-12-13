package com.technova.tagstudio;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.technova.tagstudio.model.AccountStatus;
import com.technova.tagstudio.model.EmailVerificationToken;
import com.technova.tagstudio.model.PasswordResetToken;
import com.technova.tagstudio.model.Role;
import com.technova.tagstudio.model.User;
import com.technova.tagstudio.repository.AdminAuditLogRepository;
import com.technova.tagstudio.repository.PasswordResetTokenRepository;
import com.technova.tagstudio.repository.UserRepository;
import com.technova.tagstudio.repository.VerificationTokenRepository;
import com.technova.tagstudio.security.ApiRateLimitFilter;
import com.technova.tagstudio.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests for Phase 7 REST API Architecture, Password Reset, RBAC,
 * Validation, Rate Limiting, and SQL Server Configuration Safeguards.
 */
@SpringBootTest
@AutoConfigureMockMvc
public class RestApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private VerificationTokenRepository verificationTokenRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private AdminAuditLogRepository auditLogRepository;

    @Autowired
    private AuthService authService;

    @Autowired
    private ApiRateLimitFilter apiRateLimitFilter;

    @BeforeEach
    public void cleanup() {
        apiRateLimitFilter.reset();
        userRepository.findAll().forEach(u -> {
            if (!"admin@technovaiq.com".equalsIgnoreCase(u.getEmail())) {
                verificationTokenRepository.deleteByUser(u);
                passwordResetTokenRepository.deleteByUser(u);
                userRepository.delete(u);
            }
        });
        auditLogRepository.deleteAll();
    }

    @Test
    public void testEndToEndAuthRegistrationVerificationLoginLogoutAndPasswordResetApi() throws Exception {
        // 1. Register via REST API
        Map<String, Object> registerPayload = Map.of(
                "fullName", "API Test User",
                "email", "api.user@example.com",
                "password", "StrongApi@2026",
                "confirmPassword", "StrongApi@2026",
                "agreeTerms", true
        );
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registerPayload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("registered"))
                .andExpect(jsonPath("$.user.email").value("api.user@example.com"))
                .andExpect(jsonPath("$.user.role").value("ROLE_USER"))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());

        // 2. Login before verification must be rejected (403 Forbidden)
        Map<String, String> loginPayload = Map.of("email", "api.user@example.com", "password", "StrongApi@2026");
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginPayload)))
                .andExpect(status().isForbidden());

        // 3. Verify email via REST API using hashed token
        User created = userRepository.findByEmailIgnoreCase("api.user@example.com").orElseThrow();
        EmailVerificationToken vToken = verificationTokenRepository.findTopByUserOrderByCreatedAtDesc(created).orElseThrow();
        String knownVerifyToken = "api-verify-token-xyz-999";
        vToken.setTokenHash(authService.hashToken(knownVerifyToken));
        verificationTokenRepository.save(vToken);

        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("token", knownVerifyToken))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true));

        // 4. Login after verification succeeds (200 OK)
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("authenticated"))
                .andExpect(jsonPath("$.user.email").value("api.user@example.com"));

        // 5. Forgot password -> generates SHA-256 hashed PasswordResetToken
        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", "api.user@example.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sent").value(true));

        PasswordResetToken resetToken = passwordResetTokenRepository.findTopByUserOrderByCreatedAtDesc(created).orElseThrow();
        assertNotNull(resetToken.getTokenHash());
        String knownResetToken = "api-reset-token-abc-123";
        resetToken.setTokenHash(authService.hashToken(knownResetToken));
        passwordResetTokenRepository.save(resetToken);

        // 6. Reset password via REST API
        Map<String, String> resetPayload = Map.of(
                "token", knownResetToken,
                "newPassword", "NewStrong@2026!",
                "confirmPassword", "NewStrong@2026!"
        );
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(resetPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reset").value(true));

        // 7. Reusing same reset token is rejected (400 Bad Request)
        mockMvc.perform(post("/api/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(resetPayload)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.reset").value(false));

        // 8. Login with new password succeeds; old password fails (401)
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginPayload)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "api.user@example.com",
                                "password", "NewStrong@2026!"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("authenticated"));
    }

    @Test
    public void testUnauthenticatedApiRequestsReceiveJson401() throws Exception {
        mockMvc.perform(get("/api/user/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    @WithMockUser(username = "regular@example.com", authorities = {"ROLE_USER"})
    public void testRegularUserGetsJson403OnAdminApi() throws Exception {
        mockMvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(403));

        mockMvc.perform(get("/api/admin/audit-logs"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    @WithMockUser(username = "admin@technovaiq.com", authorities = {"ROLE_ADMIN"})
    public void testAdminApiUserManagementAuditLogsAndCsrfEnforcement() throws Exception {
        User target = userRepository.save(new User(
                "Managed User", "managed@example.com", "$2a$12$dummyhash", Role.ROLE_USER, AccountStatus.PENDING_VERIFICATION));

        // Dashboard stats & search
        mockMvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers").value(greaterThanOrEqualTo(2)));

        mockMvc.perform(get("/api/admin/users").param("query", "managed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].email").value("managed@example.com"));

        // State-changing admin API without CSRF token must be rejected (403)
        mockMvc.perform(post("/api/admin/users/" + target.getId() + "/activate"))
                .andExpect(status().isForbidden());

        // Activate, lock, unlock, disable, delete with CSRF token
        mockMvc.perform(post("/api/admin/users/" + target.getId() + "/activate").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("activated"));

        mockMvc.perform(post("/api/admin/users/" + target.getId() + "/lock").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("locked"));

        mockMvc.perform(post("/api/admin/users/" + target.getId() + "/disable").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("disabled"));

        // Last active admin protection returns 409 Conflict via REST API
        User admin = userRepository.findByEmailIgnoreCase("admin@technovaiq.com").orElseThrow();
        mockMvc.perform(post("/api/admin/users/" + admin.getId() + "/demote").with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        mockMvc.perform(delete("/api/admin/users/" + target.getId()).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("deleted"));

        // Audit logs reflect all 4 admin actions
        mockMvc.perform(get("/api/admin/audit-logs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(4))));
    }

    @Test
    public void testTagGenerationAndYoutubeApiAndValidation() throws Exception {
        Map<String, Object> tagReq = Map.of(
                "channelName", "TechNova IQ",
                "videoTopic", "SQL Server Indexing",
                "selectedCategories", java.util.List.of("database")
        );
        mockMvc.perform(post("/api/tags/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(tagReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.videoTopic").value("SQL Server Indexing"))
                .andExpect(jsonPath("$.metadata.titleOptions").isArray());

        mockMvc.perform(get("/api/youtube/activity").param("q", "SQL Server"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("active"));

        // Blank query returns 400 Bad Request
        mockMvc.perform(get("/api/youtube/activity").param("q", "   "))
                .andExpect(status().isBadRequest());

        // Validation error on invalid register payload returns 400 Bad Request
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"\",\"email\":\"not-an-email\",\"password\":\"123\",\"confirmPassword\":\"456\",\"agreeTerms\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    public void testRateLimitingReturnsHttp429OnExcessiveAuthCalls() throws Exception {
        for (int i = 0; i < 20; i++) {
            mockMvc.perform(post("/api/auth/verify-email")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"token\":\"invalid-token-" + i + "\"}"));
        }
        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"over-limit\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429));
    }

    @Test
    public void testSqlServerConfigurationAndBackupDeliverablesArePresentAndClean() throws Exception {
        String mainProps = Files.readString(Path.of("src/main/resources/application.properties"));
        assertTrue(mainProps.contains("spring.datasource.url=${DB_URL:}"));
        assertTrue(mainProps.contains("spring.datasource.username=${DB_USERNAME:}"));
        assertTrue(mainProps.contains("spring.datasource.password=${DB_PASSWORD:}"));
        assertTrue(mainProps.contains("com.microsoft.sqlserver.jdbc.SQLServerDriver"));
        assertTrue(mainProps.contains("spring.jpa.hibernate.ddl-auto=validate"));
        assertTrue(mainProps.contains("spring.flyway.enabled=${FLYWAY_ENABLED:true}"));
        assertFalse(mainProps.contains("jdbc:h2:file:"), "Runtime config must not use H2 file DB");

        Path sqlScript = Path.of("database/backup/TechNovaTagStudio.sql");
        Path bakFile = Path.of("database/backup/TechNovaTagStudio.bak");
        assertTrue(Files.exists(sqlScript), "TechNovaTagStudio.sql must exist");
        assertTrue(Files.exists(bakFile), "TechNovaTagStudio.bak must exist");
        assertTrue(Files.size(bakFile) > 100_000, "TechNovaTagStudio.bak must be a genuine non-empty SQL Server backup");

        String ddl = Files.readString(sqlScript);
        assertTrue(ddl.contains("CREATE DATABASE [TechNovaTagStudio]"));
        assertTrue(ddl.contains("CREATE TABLE dbo.users"));
        assertFalse(ddl.contains("Admin@TechNova2026!"), "SQL script must never contain plaintext passwords");
    }
}
