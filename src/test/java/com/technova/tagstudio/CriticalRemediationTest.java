package com.technova.tagstudio;

import com.technova.tagstudio.dto.ChatMessageDTO;
import com.technova.tagstudio.exception.GlobalExceptionHandler;
import com.technova.tagstudio.model.Role;
import com.technova.tagstudio.model.User;
import com.technova.tagstudio.repository.AdminAuditLogRepository;
import com.technova.tagstudio.repository.UserRepository;
import com.technova.tagstudio.security.DataInitializer;
import com.technova.tagstudio.service.ChatService;
import com.technova.tagstudio.service.EmailService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.stereotype.Controller;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Focused verification suite for Phase 6 Critical Code Review Remediation (C1-C7).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(CriticalRemediationTest.PreAuthorizeTestControllerConfig.class)
@ExtendWith(OutputCaptureExtension.class)
public class CriticalRemediationTest {

    @TestConfiguration
    static class PreAuthorizeTestControllerConfig {
        @Controller
        static class PreAuthorizeTestController {
            @GetMapping("/test-security/preauthorize-admin")
            @PreAuthorize("hasAuthority('ROLE_ADMIN')")
            @ResponseBody
            public String adminOnlyMethod() {
                return "ok";
            }
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ChatService chatService;

    @Autowired
    private GlobalExceptionHandler globalExceptionHandler;

    @Value("${spring.datasource.url}")
    private String datasourceUrl;

    // -------------------------------------------------------------------------
    // C7: Test Database Isolation
    // -------------------------------------------------------------------------

    @Test
    public void testC7_TestDatasourceIsIsolatedInMemory() {
        assertNotNull(datasourceUrl);
        assertTrue(datasourceUrl.startsWith("jdbc:h2:mem:"),
                "Test suite must run against in-memory H2, got: " + datasourceUrl);
        assertFalse(datasourceUrl.contains("jdbc:h2:file:"),
                "Test suite must never connect to persistent file H2 database");
    }

    // -------------------------------------------------------------------------
    // C6: Hardcoded Admin Password Removal & Secure Bootstrap Defaults
    // -------------------------------------------------------------------------

    @Test
    public void testC6_BootstrapDisabledByDefaultCreatesNoAdmin() {
        UserRepository userRepo = mock(UserRepository.class);
        AdminAuditLogRepository auditRepo = mock(AdminAuditLogRepository.class);
        DataInitializer initializer = new DataInitializer(userRepo, auditRepo, new BCryptPasswordEncoder(4));

        ReflectionTestUtils.setField(initializer, "bootstrapEnabled", false);
        ReflectionTestUtils.setField(initializer, "adminName", "TechNova Administrator");
        ReflectionTestUtils.setField(initializer, "adminEmail", "admin@technovaiq.com");
        ReflectionTestUtils.setField(initializer, "adminPassword", "");

        initializer.run();

        verify(userRepo, never()).save(any(User.class));
        verify(auditRepo, never()).save(any());
    }

    @Test
    public void testC6_BootstrapFailsFastWhenEnabledWithMissingOrWeakPassword() {
        UserRepository userRepo = mock(UserRepository.class);
        AdminAuditLogRepository auditRepo = mock(AdminAuditLogRepository.class);
        when(userRepo.countByRole(Role.ROLE_ADMIN)).thenReturn(0L);
        when(userRepo.existsByEmailIgnoreCase("admin@technovaiq.com")).thenReturn(false);

        DataInitializer initializer = new DataInitializer(userRepo, auditRepo, new BCryptPasswordEncoder(4));
        ReflectionTestUtils.setField(initializer, "bootstrapEnabled", true);
        ReflectionTestUtils.setField(initializer, "adminName", "TechNova Administrator");
        ReflectionTestUtils.setField(initializer, "adminEmail", "admin@technovaiq.com");

        for (String invalidPassword : new String[]{"", "   ", "TooWeakPwd1", "Short@1", "alllowercase123!", "NoDigitsOrSpecials"}) {
            ReflectionTestUtils.setField(initializer, "adminPassword", invalidPassword);
            IllegalStateException ex = assertThrows(IllegalStateException.class, initializer::run,
                    "Expected IllegalStateException for weak/missing password");
            if (!invalidPassword.trim().isEmpty()) {
                assertFalse(ex.getMessage().contains(invalidPassword),
                        "Exception message must never leak the password value");
            }
        }

        verify(userRepo, never()).save(any(User.class));
    }

    @Test
    public void testC6_BootstrapSucceedsWithExplicitStrongPassword() {
        UserRepository userRepo = mock(UserRepository.class);
        AdminAuditLogRepository auditRepo = mock(AdminAuditLogRepository.class);
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
        when(userRepo.countByRole(Role.ROLE_ADMIN)).thenReturn(0L);
        when(userRepo.existsByEmailIgnoreCase("admin@technovaiq.com")).thenReturn(false);
        when(userRepo.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(1L);
            return u;
        });

        DataInitializer initializer = new DataInitializer(userRepo, auditRepo, encoder);
        ReflectionTestUtils.setField(initializer, "bootstrapEnabled", true);
        ReflectionTestUtils.setField(initializer, "adminName", "TechNova Administrator");
        ReflectionTestUtils.setField(initializer, "adminEmail", "admin@technovaiq.com");
        ReflectionTestUtils.setField(initializer, "adminPassword", "StrongAdmin#Pass99");

        initializer.run();

        verify(userRepo, times(1)).save(any(User.class));
        verify(auditRepo, times(1)).save(any());
    }

    @Test
    public void testC6_MainConfigAndInitializerContainNoHardcodedAdminPassword() throws Exception {
        String mainProps = Files.readString(Path.of("src/main/resources/application.properties"));
        String initializerSource = Files.readString(
                Path.of("src/main/java/com/technova/tagstudio/security/DataInitializer.java"));

        assertTrue(mainProps.contains("app.bootstrap.admin.enabled=${BOOTSTRAP_ADMIN_ENABLED:false}"),
                "Admin bootstrap must be disabled by default in application.properties");
        assertTrue(mainProps.contains("app.bootstrap.admin.password=${ADMIN_PASSWORD:}"),
                "Admin password must not have a hardcoded fallback in application.properties");
        assertFalse(mainProps.contains("Admin@TechNova2026!"),
                "Old hardcoded admin password must be removed from application.properties");
        assertFalse(initializerSource.contains("Admin@TechNova2026!"),
                "Old hardcoded admin password must be removed from DataInitializer.java");
    }

    // -------------------------------------------------------------------------
    // C5: GlobalExceptionHandler Spring Security Exception Propagation
    // -------------------------------------------------------------------------

    @Test
    @WithMockUser(username = "regular@example.com", authorities = {"ROLE_USER"})
    public void testC5_PreAuthorizeDenialRedirectsToAccessDeniedNotHttp500() throws Exception {
        mockMvc.perform(get("/test-security/preauthorize-admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/access-denied"));
    }

    @Test
    public void testC5_UnauthenticatedPreAuthorizeRedirectsToLoginNotHttp500() throws Exception {
        mockMvc.perform(get("/test-security/preauthorize-admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @WithMockUser(username = "admin@technovaiq.com", authorities = {"ROLE_ADMIN"})
    public void testC5_AdminAllowedThroughPreAuthorize() throws Exception {
        mockMvc.perform(get("/test-security/preauthorize-admin"))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));
    }

    @Test
    public void testC5_GlobalExceptionHandlerRethrowsAuthenticationException() {
        BadCredentialsException authEx = new BadCredentialsException("bad creds");
        assertThrows(BadCredentialsException.class,
                () -> globalExceptionHandler.handleAuthenticationException(authEx));
    }

    // -------------------------------------------------------------------------
    // C4: Plaintext Email Verification Token Log Redaction
    // -------------------------------------------------------------------------

    @Test
    public void testC4_VerificationTokenNeverLoggedByDefaultEvenOnSmtpFailure(CapturedOutput output) {
        EmailService emailService = new EmailService();
        JavaMailSender failingSender = mock(JavaMailSender.class);
        when(failingSender.createMimeMessage()).thenThrow(new MailSendException("SMTP unavailable"));

        ReflectionTestUtils.setField(emailService, "mailSender", failingSender);
        ReflectionTestUtils.setField(emailService, "mailFrom", "noreply@technovaiq.com");
        ReflectionTestUtils.setField(emailService, "baseUrl", "http://localhost:8081");
        ReflectionTestUtils.setField(emailService, "tokenExpiryHours", 24);
        ReflectionTestUtils.setField(emailService, "logVerificationLink", false);

        String secretToken = "SUPER_SECRET_TOKEN_C4_DO_NOT_LOG_987654321";
        emailService.sendVerificationEmail("user@example.com", "Test User", secretToken);

        // Also test mock mode (null mailSender)
        ReflectionTestUtils.setField(emailService, "mailSender", null);
        String secretTokenMock = "SUPER_SECRET_TOKEN_C4_MOCK_123456789";
        emailService.sendVerificationEmail("user2@example.com", "Test User 2", secretTokenMock);

        String logs = output.getAll();
        assertFalse(logs.contains(secretToken), "Plaintext token must NEVER appear in logs on SMTP failure");
        assertFalse(logs.contains(secretTokenMock), "Plaintext token must NEVER appear in logs in mock mode");
        assertFalse(logs.contains("verify-email?token="), "Verification URL with token must NEVER be logged by default");
    }

    @Test
    public void testC4_VerificationLinkLoggedOnlyWhenDevFlagExplicitlyEnabled(CapturedOutput output) {
        EmailService emailService = new EmailService();
        ReflectionTestUtils.setField(emailService, "mailSender", null);
        ReflectionTestUtils.setField(emailService, "mailFrom", "noreply@technovaiq.com");
        ReflectionTestUtils.setField(emailService, "baseUrl", "http://localhost:8081");
        ReflectionTestUtils.setField(emailService, "tokenExpiryHours", 24);
        ReflectionTestUtils.setField(emailService, "logVerificationLink", true);

        String devToken = "DEV_OPT_IN_TOKEN_C4_12345";
        emailService.sendVerificationEmail("dev@example.com", "Dev User", devToken);

        String logs = output.getAll();
        assertTrue(logs.contains("[DEV-ONLY]") && logs.contains(devToken),
                "Verification link should be logged only when dev-only flag is explicitly enabled");
    }

    // -------------------------------------------------------------------------
    // C3: Configurable Valid Gemini Model Default
    // -------------------------------------------------------------------------

    @Test
    public void testC3_GeminiModelConfigurableAndDefaultsToValidModel() throws Exception {
        String mainProps = Files.readString(Path.of("src/main/resources/application.properties"));
        assertTrue(mainProps.contains("gemini.model=${GEMINI_MODEL:gemini-3.5-flash-lite}"),
                "gemini.model must be env-configurable and default to gemini-3.5-flash-lite");
        assertFalse(mainProps.contains("gemini-3.8-flash"),
                "Invalid gemini-3.8-flash model must be removed from application.properties");

        List<ChatMessageDTO> messages = List.of(new ChatMessageDTO("user", "Write a title"));

        String defaultBody = chatService.buildRequestBody(messages, "Docker", "TechNova IQ", List.of("devops"));
        assertTrue(defaultBody.contains("\"model\":\"gemini-3.5-flash-lite\""),
                "ChatService request body must use valid default model gemini-3.5-flash-lite, got: " + defaultBody);

        ChatService customModelService = new ChatService();
        ReflectionTestUtils.setField(customModelService, "model", "gemini-2.5-pro");
        String customBody = customModelService.buildRequestBody(messages, "Docker", "TechNova IQ", List.of("devops"));
        assertTrue(customBody.contains("\"model\":\"gemini-2.5-pro\""),
                "ChatService must honor configured gemini.model value");
    }

    // -------------------------------------------------------------------------
    // C2 & C1: Safe DOM Rendering in Studio AI Chat & Prompt Tab cleanTopic Fix
    // -------------------------------------------------------------------------

    @Test
    public void testC2_StudioAiChatRendersReplySafelyWithoutInnerHtml() throws Exception {
        String appJs = Files.readString(Path.of("src/main/resources/static/js/app.js"));

        assertFalse(appJs.contains("botMsgDiv.innerHTML"),
                "Studio AI chat reply must not use botMsgDiv.innerHTML");
        assertFalse(appJs.contains("data.reply.replace"),
                "Studio AI chat reply must not interpolate HTML <br> tags from untrusted data.reply");
        assertFalse(appJs.contains("msg.innerHTML = content"),
                "appendChatMsg must not assign untrusted content to innerHTML");
        assertTrue(appJs.contains("msgBody.textContent = data.reply"),
                "Studio AI chat reply must render untrusted content via textContent");
        assertTrue(appJs.contains("msgBody.style.whiteSpace = 'pre-wrap'"),
                "Studio AI chat reply must preserve readable multi-line formatting via white-space: pre-wrap");

        mockMvc.perform(get("/js/app.js"))
                .andExpect(status().isOk());
    }

    @Test
    public void testC1_PromptTabRenderPromptContentDefinesCleanTopic() throws Exception {
        String appJs = Files.readString(Path.of("src/main/resources/static/js/app.js"));

        assertTrue(appJs.contains("renderPromptContent(entry.data, contentContainer, entry.id, entry.topic)"),
                "renderPromptHistory must pass entry.topic to renderPromptContent");
        assertTrue(appJs.contains("function renderPromptContent(data, container, entryId, topic)"),
                "renderPromptContent must accept topic parameter");
        assertTrue(appJs.contains("const cleanTopic = topic || cleanTopicString(data.videoTopic || '')"),
                "renderPromptContent must define cleanTopic before calling optimizeDescriptionTemplate");
    }
}
