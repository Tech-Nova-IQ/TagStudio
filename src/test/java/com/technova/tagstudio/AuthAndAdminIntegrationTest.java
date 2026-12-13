package com.technova.tagstudio;

import com.technova.tagstudio.dto.RegisterRequestDTO;
import com.technova.tagstudio.model.AccountStatus;
import com.technova.tagstudio.model.EmailVerificationToken;
import com.technova.tagstudio.model.Role;
import com.technova.tagstudio.model.User;
import com.technova.tagstudio.repository.AdminAuditLogRepository;
import com.technova.tagstudio.repository.UserRepository;
import com.technova.tagstudio.repository.VerificationTokenRepository;
import com.technova.tagstudio.service.AdminService;
import com.technova.tagstudio.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
public class AuthAndAdminIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private AdminService adminService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private VerificationTokenRepository tokenRepository;

    @Autowired
    private AdminAuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Value("${spring.datasource.url}")
    private String datasourceUrl;

    @Value("${app.bootstrap.admin.password}")
    private String bootstrapAdminPassword;

    @BeforeEach
    public void setup() {
        // Clean up test non-admin users and audit logs inside isolated in-memory test DB
        userRepository.findAll().forEach(u -> {
            if (!"admin@technovaiq.com".equalsIgnoreCase(u.getEmail())) {
                tokenRepository.deleteByUser(u);
                userRepository.delete(u);
            }
        });
        auditLogRepository.deleteAll();
    }

    @Test
    public void testDatabaseIsIsolatedInMemory() {
        assertNotNull(datasourceUrl, "Datasource URL must be configured");
        assertTrue(datasourceUrl.startsWith("jdbc:h2:mem:"),
                "Tests must run against an isolated in-memory H2 database, got: " + datasourceUrl);
        assertFalse(datasourceUrl.contains("jdbc:h2:file:"),
                "Tests must never connect to the persistent file-based H2 database");
    }

    @Test
    public void testFirstAdministratorBootstrap() {
        Optional<User> adminOpt = userRepository.findByEmailIgnoreCase("admin@technovaiq.com");
        assertTrue(adminOpt.isPresent(), "Bootstrap admin must exist");
        User admin = adminOpt.get();
        assertEquals(Role.ROLE_ADMIN, admin.getRole(), "Bootstrap user must have ROLE_ADMIN");
        assertEquals(AccountStatus.ACTIVE, admin.getAccountStatus(), "Bootstrap user must be ACTIVE");
        assertTrue(admin.isEmailVerified(), "Bootstrap user must be email verified");
        assertTrue(passwordEncoder.matches(bootstrapAdminPassword, admin.getPasswordHash()),
                "Bootstrap password must match configured test password");
    }

    @Test
    public void testUserRegistrationAndPendingVerificationStatus() {
        RegisterRequestDTO dto = new RegisterRequestDTO();
        dto.setFullName("John Doe");
        dto.setEmail("john.doe@example.com");
        dto.setPassword("Secret@1234");
        dto.setConfirmPassword("Secret@1234");
        dto.setAgreeTerms(true);

        User registered = authService.registerUser(dto);

        assertNotNull(registered.getId());
        assertEquals(Role.ROLE_USER, registered.getRole(), "New users must receive ROLE_USER");
        assertEquals(AccountStatus.PENDING_VERIFICATION, registered.getAccountStatus(), "New users must be PENDING_VERIFICATION");
        assertFalse(registered.isEmailVerified(), "Email must not be verified initially");

        // Verify token was stored hashed
        Optional<EmailVerificationToken> tokenOpt = tokenRepository.findTopByUserOrderByCreatedAtDesc(registered);
        assertTrue(tokenOpt.isPresent(), "Verification token record must be created in DB");
        EmailVerificationToken token = tokenOpt.get();
        assertNotNull(token.getTokenHash());
        assertFalse(token.getTokenHash().isEmpty());
        assertNull(token.getUsedAt(), "Token must not be used yet");
        assertTrue(token.getExpiresAt().isAfter(LocalDateTime.now()), "Token expiration must be in the future");
    }

    @Test
    public void testEmailVerificationWorkflow() {
        RegisterRequestDTO dto = new RegisterRequestDTO();
        dto.setFullName("Alice Smith");
        dto.setEmail("alice.smith@example.com");
        dto.setPassword("AlicePass@2026");
        dto.setConfirmPassword("AlicePass@2026");
        dto.setAgreeTerms(true);

        User user = authService.registerUser(dto);
        EmailVerificationToken token = tokenRepository.findTopByUserOrderByCreatedAtDesc(user).orElseThrow();

        // 1. Simulate invalid token
        AuthService.VerificationResult invalidResult = authService.verifyEmailToken("completely-invalid-token");
        assertFalse(invalidResult.success(), "Invalid token must be rejected");

        // 2. We need the plaintext token to test successful verification.
        // Let's test by generating a known token
        String testPlainToken = "test-plain-token-alice-12345";
        String testHash = authService.hashToken(testPlainToken);
        token.setTokenHash(testHash);
        tokenRepository.save(token);

        AuthService.VerificationResult successResult = authService.verifyEmailToken(testPlainToken);
        assertTrue(successResult.success(), "Valid token must succeed");

        User updatedUser = userRepository.findById(user.getId()).orElseThrow();
        assertTrue(updatedUser.isEmailVerified(), "User emailVerified must be true");
        assertEquals(AccountStatus.ACTIVE, updatedUser.getAccountStatus(), "User accountStatus must be ACTIVE");

        // 3. Test token reuse prevention (single use)
        AuthService.VerificationResult reuseResult = authService.verifyEmailToken(testPlainToken);
        assertFalse(reuseResult.success(), "Previously used token must be rejected");
        assertTrue(reuseResult.message().contains("already been used"));
    }

    @Test
    public void testExpiredVerificationTokenRejection() {
        RegisterRequestDTO dto = new RegisterRequestDTO();
        dto.setFullName("Bob Marley");
        dto.setEmail("bob.marley@example.com");
        dto.setPassword("BobPassword@99");
        dto.setConfirmPassword("BobPassword@99");
        dto.setAgreeTerms(true);

        User user = authService.registerUser(dto);
        EmailVerificationToken token = tokenRepository.findTopByUserOrderByCreatedAtDesc(user).orElseThrow();

        String expiredPlainToken = "expired-token-bob-999";
        token.setTokenHash(authService.hashToken(expiredPlainToken));
        token.setExpiresAt(LocalDateTime.now().minusHours(2)); // Expired 2 hours ago
        tokenRepository.save(token);

        AuthService.VerificationResult expiredResult = authService.verifyEmailToken(expiredPlainToken);
        assertFalse(expiredResult.success(), "Expired token must be rejected");
        assertTrue(expiredResult.message().contains("expired"));
    }

    @Test
    public void testRoleBasedAccessControlMockMvc() throws Exception {
        // 1. Unauthenticated request to /dashboard redirects to /login
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        // 2. Unauthenticated request to /admin/dashboard redirects to /login
        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));

        // 3. Public endpoints accessible without authentication
        mockMvc.perform(get("/"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/login"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/register"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "regular@example.com", authorities = {"ROLE_USER"})
    public void testUserCannotAccessAdminEndpoints() throws Exception {
        // Normal user with ROLE_USER must be denied access to /admin/** and redirected to /access-denied
        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/access-denied"));

        mockMvc.perform(post("/admin/users/1/activate").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/access-denied"));
    }

    @Test
    @WithMockUser(username = "admin@technovaiq.com", authorities = {"ROLE_ADMIN"})
    public void testAdminCanAccessAdminEndpoints() throws Exception {
        mockMvc.perform(get("/admin/dashboard"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin/dashboard"))
                .andExpect(model().attributeExists("stats"))
                .andExpect(model().attributeExists("users"));
    }

    @Test
    public void testAdminCannotDemoteOrDeleteLastActiveAdministrator() {
        User admin = userRepository.findByEmailIgnoreCase("admin@technovaiq.com").orElseThrow();

        // Attempting to demote the only admin must throw IllegalStateException
        IllegalStateException demoteEx = assertThrows(IllegalStateException.class, () -> {
            adminService.demoteToUser(admin.getId(), admin);
        });
        assertTrue(demoteEx.getMessage().contains("last active administrator"));

        // Attempting to delete the only admin must throw exception
        IllegalStateException deleteEx = assertThrows(IllegalStateException.class, () -> {
            adminService.deleteUser(admin.getId(), admin);
        });
        assertTrue(deleteEx.getMessage().contains("last active administrator"));
    }

    @Test
    public void testAdminUserManagementWorkflowWithAuditLog() {
        // Create user
        User targetUser = new User("Target User", "target@example.com", "passHash", Role.ROLE_USER, AccountStatus.PENDING_VERIFICATION);
        targetUser = userRepository.save(targetUser);

        User admin = userRepository.findByEmailIgnoreCase("admin@technovaiq.com").orElseThrow();

        // 1. Activate
        adminService.activateUser(targetUser.getId(), admin);
        User activated = userRepository.findById(targetUser.getId()).orElseThrow();
        assertEquals(AccountStatus.ACTIVE, activated.getAccountStatus());
        assertTrue(activated.isEmailVerified());

        // 2. Lock
        adminService.lockUser(targetUser.getId(), admin);
        User locked = userRepository.findById(targetUser.getId()).orElseThrow();
        assertEquals(AccountStatus.LOCKED, locked.getAccountStatus());

        // 3. Unlock
        adminService.unlockUser(targetUser.getId(), admin);
        User unlocked = userRepository.findById(targetUser.getId()).orElseThrow();
        assertEquals(AccountStatus.ACTIVE, unlocked.getAccountStatus());

        // 4. Promote
        adminService.promoteToAdmin(targetUser.getId(), admin);
        User promoted = userRepository.findById(targetUser.getId()).orElseThrow();
        assertEquals(Role.ROLE_ADMIN, promoted.getRole());

        // 5. Demote
        adminService.demoteToUser(targetUser.getId(), admin);
        User demoted = userRepository.findById(targetUser.getId()).orElseThrow();
        assertEquals(Role.ROLE_USER, demoted.getRole());

        // Verify audit logs exist
        assertTrue(auditLogRepository.count() >= 5, "Audit logs must record all administrative actions");
    }

    @Test
    @WithMockUser(username = "user@example.com", authorities = {"ROLE_USER"})
    public void testAuthenticatedHomePageSignOutButtonAndLogoutFlow() throws Exception {
        String html = mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertTrue(html.contains("class=\"nav-signout\""), "Sign Out button should use crisp .nav-signout styling");
        assertTrue(html.contains("action=\"/logout\""), "Sign Out form should post to /logout");
        assertTrue(html.contains("name=\"_csrf\""), "Sign Out form should include CSRF token");
        assertFalse(html.contains("color:#94a3b8;background:transparent;border:1px solid #3a4553"),
                "Sign Out button should no longer use dimmed/disabled-looking inline colors");

        mockMvc.perform(post("/logout").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout=true"));
    }

    @Test
    public void testResendVerificationPreservesTokenWhenDevFallbackLinkIsLogged() {
        User pendingUser = userRepository.save(new User(
                "Pending Dev User", "pending.dev@example.com",
                passwordEncoder.encode("StrongPass#2026"), Role.ROLE_USER, AccountStatus.PENDING_VERIFICATION));

        com.technova.tagstudio.service.EmailService emailSvc =
                (com.technova.tagstudio.service.EmailService) org.springframework.test.util.ReflectionTestUtils.getField(authService, "emailService");
        Boolean origMailEnabled = (Boolean) org.springframework.test.util.ReflectionTestUtils.getField(emailSvc, "mailEnabled");
        Boolean origLogLink = (Boolean) org.springframework.test.util.ReflectionTestUtils.getField(emailSvc, "logVerificationLink");

        try {
            // Case 1: SMTP enabled + fails (no mailSender/unreachable) + dev fallback link logging enabled -> token MUST remain valid
            org.springframework.test.util.ReflectionTestUtils.setField(emailSvc, "mailEnabled", true);
            org.springframework.test.util.ReflectionTestUtils.setField(emailSvc, "logVerificationLink", true);

            AuthService.ResendResult devRes = authService.resendVerificationEmail(pendingUser.getEmail());
            assertTrue(devRes.success(), "Fallback dev link logging should return success");
            assertTrue(tokenRepository.findTopByUserOrderByCreatedAtDesc(pendingUser).isPresent(),
                    "Logged fallback verification link token must NOT be deleted");

            // Reset tokens for Case 2: SMTP enabled + fails + dev fallback link logging disabled -> token deleted & error returned
            tokenRepository.deleteByUser(pendingUser);
            org.springframework.test.util.ReflectionTestUtils.setField(emailSvc, "mailEnabled", true);
            org.springframework.test.util.ReflectionTestUtils.setField(emailSvc, "logVerificationLink", false);

            AuthService.ResendResult errRes = authService.resendVerificationEmail(pendingUser.getEmail());
            assertFalse(errRes.success(), "Failed SMTP delivery without link logging must return failure");
            assertTrue(tokenRepository.findTopByUserOrderByCreatedAtDesc(pendingUser).isEmpty(),
                    "Failed SMTP delivery without link logging must clean up token to avoid 2-minute cooldown trap");
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(emailSvc, "mailEnabled", origMailEnabled);
            org.springframework.test.util.ReflectionTestUtils.setField(emailSvc, "logVerificationLink", origLogLink);
        }
    }

    @Test
    public void testEmailServiceAutoEnablesForUpgradedSmtpDeploymentsAndPasswordResetRetriesAfterSmtpError() {
        com.technova.tagstudio.service.EmailService probe = new com.technova.tagstudio.service.EmailService();
        // 1. Existing deployment upgrade: MAIL_ENABLED unset, custom SMTP host set -> auto-enables
        org.springframework.test.util.ReflectionTestUtils.setField(probe, "mailEnabledConfig", "");
        org.springframework.test.util.ReflectionTestUtils.setField(probe, "mailHost", "smtp.gmail.com");
        org.springframework.test.util.ReflectionTestUtils.setField(probe, "mailUsername", "");
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(probe, "initMailEnabled");
        assertTrue(probe.isMailEnabled(), "Upgraded SMTP deployment with custom MAIL_HOST must auto-enable mail");

        // 2. Fresh local setup: MAIL_ENABLED unset, localhost host, blank username -> stays disabled
        org.springframework.test.util.ReflectionTestUtils.setField(probe, "mailHost", "localhost");
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(probe, "initMailEnabled");
        assertFalse(probe.isMailEnabled(), "Unconfigured localhost SMTP must default to disabled");

        // 3. Explicit MAIL_ENABLED=false overrides custom SMTP host
        org.springframework.test.util.ReflectionTestUtils.setField(probe, "mailEnabledConfig", "false");
        org.springframework.test.util.ReflectionTestUtils.setField(probe, "mailHost", "smtp.gmail.com");
        org.springframework.test.util.ReflectionTestUtils.invokeMethod(probe, "initMailEnabled");
        assertFalse(probe.isMailEnabled(), "Explicit MAIL_ENABLED=false must override host detection");

        // 4. Password reset SMTP failure when mailEnabled=true clears token so immediate retry is not locked out
        User activeUser = userRepository.save(new User(
                "Reset Retry User", "reset.retry@example.com",
                passwordEncoder.encode("StrongPass#2026"), Role.ROLE_USER, AccountStatus.ACTIVE));
        com.technova.tagstudio.service.EmailService emailSvc =
                (com.technova.tagstudio.service.EmailService) org.springframework.test.util.ReflectionTestUtils.getField(authService, "emailService");
        Boolean origMailEnabled = (Boolean) org.springframework.test.util.ReflectionTestUtils.getField(emailSvc, "mailEnabled");
        Boolean origLogLink = (Boolean) org.springframework.test.util.ReflectionTestUtils.getField(emailSvc, "logVerificationLink");
        try {
            org.springframework.test.util.ReflectionTestUtils.setField(emailSvc, "mailEnabled", true);
            org.springframework.test.util.ReflectionTestUtils.setField(emailSvc, "logVerificationLink", false);

            AuthService.ResendResult first = authService.requestPasswordReset(activeUser.getEmail());
            assertFalse(first.success(), "SMTP delivery failure during password reset must report failure");
            AuthService.ResendResult immediateRetry = authService.requestPasswordReset(activeUser.getEmail());
            assertFalse(immediateRetry.message().contains("2 minutes"),
                    "Failed password reset delivery must not lock user into 2-minute cooldown");
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(emailSvc, "mailEnabled", origMailEnabled);
            org.springframework.test.util.ReflectionTestUtils.setField(emailSvc, "logVerificationLink", origLogLink);
        }
    }
}
