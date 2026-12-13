package com.technova.tagstudio;

import com.technova.tagstudio.dto.ChatMessageDTO;
import com.technova.tagstudio.dto.ChatRequestDTO;
import com.technova.tagstudio.dto.ChatResponseDTO;
import com.technova.tagstudio.model.AccountStatus;
import com.technova.tagstudio.model.Role;
import com.technova.tagstudio.model.StudioAiAuditLog;
import com.technova.tagstudio.model.StudioAiConversation;
import com.technova.tagstudio.model.StudioAiIntent;
import com.technova.tagstudio.model.User;
import com.technova.tagstudio.repository.*;
import com.technova.tagstudio.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Phase 9 Verification Suite:
 * - Studio AI SQL Server / JPA persistence for conversations, messages, RAG metadata, feedback, and audit logs
 * - Strict per-user conversation/message/feedback ownership isolation (IDOR prevention)
 * - CSRF, RBAC, validation, and user deletion FK cleanup
 */
@SpringBootTest
@AutoConfigureMockMvc
public class StudioAiPersistenceIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private StudioAiConversationRepository conversationRepository;

    @Autowired
    private StudioAiMessageRepository messageRepository;

    @Autowired
    private StudioAiFeedbackRepository feedbackRepository;

    @SpyBean
    private StudioAiAuditLogRepository studioAiAuditLogRepository;

    @Autowired
    private StudioAiPersistenceService persistenceService;

    @Autowired
    private IntentClassifierService intentClassifier;

    @Autowired
    private KnowledgeRetrievalService retrievalService;

    @Autowired
    private CreatorAssistantService creatorAssistantService;

    @Autowired
    private AdminService adminService;

    private User userA;
    private User userB;

    @BeforeEach
    public void setupUsers() {
        reset(studioAiAuditLogRepository);
        studioAiAuditLogRepository.deleteAll();
        feedbackRepository.deleteAll();
        messageRepository.deleteAll();
        conversationRepository.deleteAll();

        userA = ensureUser("creator.a@example.com", "Creator A");
        userB = ensureUser("creator.b@example.com", "Creator B");
    }

    private User ensureUser(String email, String name) {
        return userRepository.findByEmailIgnoreCase(email).orElseGet(() ->
                userRepository.save(new User(name, email, "$2a$12$dummyhashvalueforpersistence123456789012345678901234", Role.ROLE_USER, AccountStatus.ACTIVE))
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testConversationPersistenceResumeFeedbackAuditAndStrictUserIsolation() throws Exception {
        // Mock Gemini HTTP client so test runs fast & offline while persisting to real JPA repositories
        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> mockResp = mock(HttpResponse.class);
        when(mockResp.statusCode()).thenReturn(200);
        when(mockResp.body()).thenReturn("{\"choices\":[{\"message\":{\"content\":\"Use 3-8 focused YouTube hashtags at the bottom of your description.\"}}]}");
        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(mockResp);

        ChatService chatService = new ChatService(intentClassifier, retrievalService, creatorAssistantService, persistenceService);
        chatService.setHttpClient(mockClient);
        ReflectionTestUtils.setField(chatService, "configuredApiKey", "TEST_PERSIST_KEY");
        ReflectionTestUtils.setField(chatService, "model", "gemini-3.5-flash-lite");
        ReflectionTestUtils.setField(chatService, "apiUrl", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions");

        // 1. User A starts a new conversation
        ChatRequestDTO turn1 = new ChatRequestDTO();
        turn1.setTopic("YouTube Hashtags");
        turn1.setChannel("TechNova IQ");
        turn1.setMessages(List.of(new ChatMessageDTO("user", "How many YouTube hashtags should I use?")));

        ChatResponseDTO resp1 = chatService.processChat(turn1, userA);
        assertNull(resp1.getError());
        assertNotNull(resp1.getConversationId(), "Conversation ID must be persisted and returned");
        assertNotNull(resp1.getMessageId(), "Assistant message ID must be persisted and returned");
        assertEquals(StudioAiIntent.SEO_EXPERT_EXPLANATION.name(), resp1.getIntent());

        Long convId = resp1.getConversationId();
        Long assistantMsgId = resp1.getMessageId();

        // 2. User A resumes the SAME conversation with a follow-up prompt
        ChatRequestDTO turn2 = new ChatRequestDTO();
        turn2.setConversationId(convId);
        turn2.setTopic("YouTube Hashtags");
        turn2.setMessages(List.of(new ChatMessageDTO("user", "Can you also explain YouTube video tags?")));

        ChatResponseDTO resp2 = chatService.processChat(turn2, userA);
        assertEquals(convId, resp2.getConversationId(), "Follow-up must append to existing conversation");

        // 3. Verify User A retrieves all 4 persisted messages (2 turns x 2 roles) with RAG metadata
        mockMvc.perform(get("/api/chat/conversations").with(user(userA.getEmail()).authorities(() -> "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(convId))
                .andExpect(jsonPath("$[0].messageCount").value(4));

        mockMvc.perform(get("/api/chat/conversations/" + convId + "/messages")
                        .with(user(userA.getEmail()).authorities(() -> "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0].role").value("user"))
                .andExpect(jsonPath("$[1].role").value("assistant"))
                .andExpect(jsonPath("$[1].modelUsed").value("gemini-3.5-flash-lite"))
                .andExpect(jsonPath("$[1].ragChunkCount").value(greaterThanOrEqualTo(1)));

        // 4. STRICT USER ISOLATION: User B cannot view, append to, rate, or delete User A's conversation
        mockMvc.perform(get("/api/chat/conversations").with(user(userB.getEmail()).authorities(() -> "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/chat/conversations/" + convId + "/messages")
                        .with(user(userB.getEmail()).authorities(() -> "ROLE_USER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/chat/conversations/" + convId).with(csrf())
                        .with(user(userB.getEmail()).authorities(() -> "ROLE_USER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/chat/messages/" + assistantMsgId + "/feedback").with(csrf())
                        .with(user(userB.getEmail()).authorities(() -> "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":1,\"comment\":\"Cross-user attempt\"}"))
                .andExpect(status().isForbidden());

        ChatRequestDTO crossUserAppend = new ChatRequestDTO();
        crossUserAppend.setConversationId(convId);
        crossUserAppend.setMessages(List.of(new ChatMessageDTO("user", "Hijack attempt")));
        assertThrows(AccessDeniedException.class, () -> chatService.processChat(crossUserAppend, userB));

        // 5. User A submits & updates feedback (CSRF required; invalid rating rejected with 400)
        mockMvc.perform(post("/api/chat/messages/" + assistantMsgId + "/feedback")
                        .with(user(userA.getEmail()).authorities(() -> "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5,\"comment\":\"No CSRF\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/chat/messages/" + assistantMsgId + "/feedback").with(csrf())
                        .with(user(userA.getEmail()).authorities(() -> "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":99,\"comment\":\"Out of range\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/chat/messages/" + assistantMsgId + "/feedback").with(csrf())
                        .with(user(userA.getEmail()).authorities(() -> "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5,\"comment\":\"Very clear YouTube SEO explanation!\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.messageId").value(assistantMsgId));

        // 6. Audit logs restricted to ROLE_ADMIN and record CHAT_COMPLETION + FEEDBACK_SUBMIT
        mockMvc.perform(get("/api/chat/audit-logs").with(user(userA.getEmail()).authorities(() -> "ROLE_USER")))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/chat/audit-logs").with(user("admin@technovaiq.com").authorities(() -> "ROLE_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(greaterThanOrEqualTo(3))));

        // 7. User A deletes own conversation cleanly (cascades messages & feedback)
        mockMvc.perform(delete("/api/chat/conversations/" + convId).with(csrf())
                        .with(user(userA.getEmail()).authorities(() -> "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("deleted"));

        assertEquals(0, conversationRepository.findByUserIdAndActiveTrueOrderByUpdatedAtDesc(userA.getId()).size());
    }

    @Test
    public void testUnauthenticatedConversationEndpointsReturnJson401() throws Exception {
        mockMvc.perform(get("/api/chat/conversations"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/chat/audit-logs"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    @WithMockUser(username = "admin@technovaiq.com", authorities = {"ROLE_ADMIN"})
    public void testAdminDeleteUserCleansUpStudioAiConversationsAndFeedback() {
        User tempUser = userRepository.save(new User(
                "Temp Creator", "temp.creator@example.com", "$2a$12$dummyhashvaluefortempcreator1234567890123456789012", Role.ROLE_USER, AccountStatus.ACTIVE));
        User admin = userRepository.findByEmailIgnoreCase("admin@technovaiq.com").orElseThrow();

        StudioAiPersistenceService.PersistedTurn saved = persistenceService.recordSuccessfulTurn(
                tempUser, null, "Docker Shorts", "TechNova IQ",
                "Give me a Shorts hook", "Start with a broken Dockerfile on screen.",
                StudioAiIntent.SHORTS_OPTIMIZATION, "gemini-3.5-flash-lite",
                List.of("YouTube Shorts SEO & Optimization [SEO_BEST_PRACTICE]"), "LEXICAL_FALLBACK", 1, 120L);
        persistenceService.submitFeedback(saved.assistantMessageId(), 5, "Great hook", tempUser);

        // Verify audit logs exist for tempUser before deletion and are preserved (no FK to users) after deletion
        long auditCountBefore = studioAiAuditLogRepository.count();
        assertTrue(auditCountBefore >= 2, "Chat completion and feedback audit logs must be recorded");

        assertDoesNotThrow(() -> adminService.deleteUser(tempUser.getId(), admin));
        assertTrue(userRepository.findById(tempUser.getId()).isEmpty());
        assertEquals(0, conversationRepository.findByUserIdAndActiveTrueOrderByUpdatedAtDesc(tempUser.getId()).size());
        assertEquals(auditCountBefore, studioAiAuditLogRepository.count(),
                "Studio AI audit records have no FK to users and must remain preserved after user deletion");
    }

    @Test
    @WithMockUser(username = "admin@technovaiq.com", authorities = {"ROLE_ADMIN"})
    public void testAdminDeleteUserCleansUpInactiveConversationsAndMessages() {
        User tempUser = userRepository.save(new User(
                "Inactive Conv Creator", "inactive.conv@example.com",
                "$2a$12$dummyhashvalueforinactiveconv12345678901234567890123", Role.ROLE_USER, AccountStatus.ACTIVE));
        User admin = userRepository.findByEmailIgnoreCase("admin@technovaiq.com").orElseThrow();

        StudioAiPersistenceService.PersistedTurn saved = persistenceService.recordSuccessfulTurn(
                tempUser, null, "Inactive History Topic", "TechNova IQ",
                "How should I optimize titles?", "Put your primary keyword near the front.",
                StudioAiIntent.SEO_EXPERT_EXPLANATION, "gemini-3.5-flash-lite",
                List.of(), "LEXICAL_FALLBACK", 0, 80L);
        persistenceService.submitFeedback(saved.assistantMessageId(), 4, "Helpful", tempUser);

        // Mark conversation inactive (retaining its messages and feedback)
        StudioAiConversation conv = conversationRepository.findById(saved.conversationId()).orElseThrow();
        conv.setActive(false);
        conversationRepository.saveAndFlush(conv);

        assertDoesNotThrow(() -> adminService.deleteUser(tempUser.getId(), admin));
        assertTrue(userRepository.findById(tempUser.getId()).isEmpty());
        assertTrue(conversationRepository.findByUserId(tempUser.getId()).isEmpty());
        assertTrue(messageRepository.findByConversationIdOrderByCreatedAtAsc(saved.conversationId()).isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testChatServiceReturnsReplyWhenPersistenceFailsWithoutWritingRecords() throws Exception {
        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> mockResp = mock(HttpResponse.class);
        when(mockResp.statusCode()).thenReturn(200);
        when(mockResp.body()).thenReturn("{\"choices\":[{\"message\":{\"content\":\"Completed Gemini reply preserved despite DB outage.\"}}]}");
        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(mockResp);

        StudioAiPersistenceService failingPersistence = mock(StudioAiPersistenceService.class);
        when(failingPersistence.recordSuccessfulTurn(
                any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyLong()))
                .thenThrow(new DataAccessResourceFailureException("Simulated SQL Server outage"));

        ChatService chatService = new ChatService(intentClassifier, retrievalService, creatorAssistantService, failingPersistence);
        chatService.setHttpClient(mockClient);
        ReflectionTestUtils.setField(chatService, "configuredApiKey", "TEST_KEY");
        ReflectionTestUtils.setField(chatService, "model", "gemini-3.5-flash-lite");
        ReflectionTestUtils.setField(chatService, "apiUrl", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions");

        ChatRequestDTO req = new ChatRequestDTO();
        req.setTopic("YouTube SEO");
        req.setMessages(List.of(new ChatMessageDTO("user", "Explain YouTube CTR vs retention")));

        ChatResponseDTO response = chatService.processChat(req, userA);
        assertNull(response.getError());
        assertEquals("Completed Gemini reply preserved despite DB outage.", response.getReply());
        assertNull(response.getConversationId());
        assertNull(response.getMessageId());
        assertEquals(0, conversationRepository.findByUserId(userA.getId()).size());

        // Immediate resubmission of the same prompt must NOT be blocked by recentQueries dedup after persistence failure
        ChatResponseDTO retryResponse = chatService.processChat(req, userA);
        assertNull(retryResponse.getError(), "Persistence failure must clear dedup entry so immediate resubmission is allowed");
        assertEquals("Completed Gemini reply preserved despite DB outage.", retryResponse.getReply());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testRecordFailedTurnRejectsCrossUserConversationBeforeAudit() throws Exception {
        StudioAiPersistenceService.PersistedTurn saved = persistenceService.recordSuccessfulTurn(
                userA, null, "Ownership Topic", "TechNova IQ",
                "Give me title ideas", "Here are three title ideas.",
                StudioAiIntent.METADATA_GENERATION, "gemini-3.5-flash-lite",
                List.of(), "LEXICAL_FALLBACK", 0, 50L);
        long auditCountBefore = studioAiAuditLogRepository.count();

        // Direct recordFailedTurn with User B passing User A's conversationId must throw before writing any audit
        assertThrows(AccessDeniedException.class, () -> persistenceService.recordFailedTurn(
                userB, saved.conversationId(), StudioAiIntent.METADATA_GENERATION, "gemini-3.5-flash-lite", 0, "ERROR"));
        // Anonymous caller passing User A's conversationId must also be rejected
        assertThrows(AccessDeniedException.class, () -> persistenceService.recordFailedTurn(
                null, saved.conversationId(), StudioAiIntent.METADATA_GENERATION, "gemini-3.5-flash-lite", 0, "ERROR"));
        assertEquals(auditCountBefore, studioAiAuditLogRepository.count(),
                "Rejected cross-user failed turn must not write any audit log records");

        // End-to-end through ChatService when Gemini returns an error with cross-user conversationId
        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> mockErr = mock(HttpResponse.class);
        when(mockErr.statusCode()).thenReturn(500);
        when(mockErr.body()).thenReturn("{\"error\":{\"message\":\"Upstream failure\"}}");
        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(mockErr);

        ChatService chatService = new ChatService(intentClassifier, retrievalService, creatorAssistantService, persistenceService);
        chatService.setHttpClient(mockClient);
        ReflectionTestUtils.setField(chatService, "configuredApiKey", "TEST_KEY");
        ReflectionTestUtils.setField(chatService, "model", "gemini-3.5-flash-lite");
        ReflectionTestUtils.setField(chatService, "apiUrl", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions");

        ChatRequestDTO crossUserFailReq = new ChatRequestDTO();
        crossUserFailReq.setConversationId(saved.conversationId());
        crossUserFailReq.setMessages(List.of(new ChatMessageDTO("user", "Cross-user failed turn probe")));

        assertThrows(AccessDeniedException.class, () -> chatService.processChat(crossUserFailReq, userB));
        assertEquals(auditCountBefore, studioAiAuditLogRepository.count());
    }

    @Test
    public void testAuditInsertFailureDoesNotRollBackCommittedConversation() {
        // Trigger a real database NOT NULL constraint failure inside the isolated REQUIRES_NEW audit insert
        doAnswer(invocation -> {
            StudioAiAuditLog arg = invocation.getArgument(0);
            arg.setAction(null); // force genuine SQL NOT NULL constraint violation on flush
            return invocation.callRealMethod();
        }).when(studioAiAuditLogRepository).saveAndFlush(any(StudioAiAuditLog.class));

        StudioAiPersistenceService.PersistedTurn saved = assertDoesNotThrow(() -> persistenceService.recordSuccessfulTurn(
                userA, null, "Audit Resilience Topic", "TechNova IQ",
                "How do YouTube chapters work?", "Add timestamps starting at 00:00 in your description.",
                StudioAiIntent.SEO_EXPERT_EXPLANATION, "gemini-3.5-flash-lite",
                List.of(), "LEXICAL_FALLBACK", 0, 95L));

        assertNotNull(saved.conversationId());
        assertNotNull(saved.assistantMessageId());
        assertTrue(conversationRepository.findByIdAndUserId(saved.conversationId(), userA.getId()).isPresent(),
                "Conversation must remain committed even when best-effort audit insert fails");
        assertEquals(2, messageRepository.findByConversationIdOrderByCreatedAtAsc(saved.conversationId()).size(),
                "User and assistant messages must remain committed after audit insert failure");
        assertEquals(0, studioAiAuditLogRepository.count(),
                "Failed audit insert must roll back only its own REQUIRES_NEW transaction");
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testChatDedupIsScopedByCallerAndConversationId() throws Exception {
        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> mockResp = mock(HttpResponse.class);
        when(mockResp.statusCode()).thenReturn(200);
        when(mockResp.body()).thenReturn("{\"choices\":[{\"message\":{\"content\":\"Scoped dedup reply.\"}}]}");
        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(mockResp);

        ChatService chatService = new ChatService(intentClassifier, retrievalService, creatorAssistantService, persistenceService);
        chatService.setHttpClient(mockClient);
        ReflectionTestUtils.setField(chatService, "configuredApiKey", "TEST_SCOPE_KEY");
        ReflectionTestUtils.setField(chatService, "model", "gemini-3.5-flash-lite");
        ReflectionTestUtils.setField(chatService, "apiUrl", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions");

        ChatRequestDTO reqA = new ChatRequestDTO();
        reqA.setTopic("YouTube Titles");
        reqA.setMessages(List.of(new ChatMessageDTO("user", "How long should YouTube titles be?")));
        ChatResponseDTO respA1 = chatService.processChat(reqA, userA);
        assertNull(respA1.getError());

        // Different caller (User B) sending the exact same prompt immediately must NOT be blocked
        ChatRequestDTO reqB = new ChatRequestDTO();
        reqB.setTopic("YouTube Titles");
        reqB.setMessages(List.of(new ChatMessageDTO("user", "How long should YouTube titles be?")));
        ChatResponseDTO respB = chatService.processChat(reqB, userB);
        assertNull(respB.getError(), "Another user sending the same prompt must not be blocked by User A's dedup key");

        // Same caller (User A) on a DIFFERENT conversationId (existing vs new) must NOT be blocked
        ChatRequestDTO reqAExistingConv = new ChatRequestDTO();
        reqAExistingConv.setConversationId(respA1.getConversationId());
        reqAExistingConv.setTopic("YouTube Titles");
        reqAExistingConv.setMessages(List.of(new ChatMessageDTO("user", "How long should YouTube titles be?")));
        ChatResponseDTO respA2 = chatService.processChat(reqAExistingConv, userA);
        assertNull(respA2.getError(), "Different conversationId for same user must have its own dedup key");

        // Same caller + same conversationId + same prompt immediately IS deduplicated
        ChatResponseDTO dupResp = chatService.processChat(reqAExistingConv, userA);
        assertNotNull(dupResp.getError());
        assertTrue(dupResp.getError().contains("Duplicate request"));
    }

    @Test
    public void testSerializeSourcesDropsTrailingEntriesWithoutCorruptingJson() throws Exception {
        List<String> oversizedSources = new java.util.ArrayList<>();
        for (int i = 0; i < 40; i++) {
            oversizedSources.add("Very Long Source Title Number " + i + " — " + "X".repeat(80));
        }

        StudioAiPersistenceService.PersistedTurn saved = persistenceService.recordSuccessfulTurn(
                userA, null, "Long Sources", "TechNova IQ",
                "Test sources", "Reply with many sources",
                StudioAiIntent.SEO_EXPERT_EXPLANATION, "gemini-3.5-flash-lite",
                oversizedSources, "LEXICAL_FALLBACK", 3, 40L);

        var msgs = messageRepository.findByConversationIdOrderByCreatedAtAsc(saved.conversationId());
        String storedJson = msgs.get(1).getRagSourcesJson();
        assertNotNull(storedJson);
        assertTrue(storedJson.length() <= 1990, "Serialized JSON must stay within 1990 chars");
        // Must parse cleanly as a valid JSON array with no mid-JSON truncation
        com.fasterxml.jackson.databind.JsonNode parsed = new com.fasterxml.jackson.databind.ObjectMapper().readTree(storedJson);
        assertTrue(parsed.isArray());
        assertTrue(parsed.size() > 0 && parsed.size() < oversizedSources.size());
        assertEquals(oversizedSources.get(0), parsed.get(0).asText());
    }

    @Test
    public void testAuthenticatedChatRequiresCsrfWhileAnonymousChatRemainsAllowed() throws Exception {
        String body = "{\"topic\":\"YouTube SEO\",\"messages\":[{\"role\":\"user\",\"content\":\"Hello\"}]}";

        // 1. Authenticated POST /api/chat WITHOUT CSRF must be rejected (403 Forbidden)
        mockMvc.perform(post("/api/chat")
                        .with(user(userA.getEmail()).authorities(() -> "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        // 2. Authenticated POST /api/chat WITH CSRF passes security & reaches controller (200 OK)
        mockMvc.perform(post("/api/chat").with(csrf())
                        .with(user(userA.getEmail()).authorities(() -> "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        // 3. Anonymous POST /api/chat WITHOUT CSRF remains available (200 OK)
        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }

    @Test
    public void testChatApiControllerHandlesUserLookupOutageWithoutBypassingOwnership() {
        ChatService mockChatService = mock(ChatService.class);
        UserRepository failingUserRepo = mock(UserRepository.class);
        when(failingUserRepo.findByEmailIgnoreCase(userA.getEmail()))
                .thenThrow(new DataAccessResourceFailureException("Simulated DB down during lookup"));
        when(mockChatService.processChat(any(ChatRequestDTO.class), org.mockito.ArgumentMatchers.isNull()))
                .thenReturn(new ChatResponseDTO("Stateless reply during DB outage"));

        com.technova.tagstudio.controller.ChatApiController controller =
                new com.technova.tagstudio.controller.ChatApiController(mockChatService, failingUserRepo);
        org.springframework.security.core.Authentication auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        userA.getEmail(), "N/A", List.of(() -> "ROLE_USER"));

        // 1. No conversationId -> falls back to stateless chat reply
        ChatRequestDTO statelessReq = new ChatRequestDTO();
        statelessReq.setMessages(List.of(new ChatMessageDTO("user", "Explain YouTube CTR")));
        var resp = controller.handleChat(statelessReq, auth);
        assertEquals(200, resp.getStatusCode().value());
        assertEquals("Stateless reply during DB outage", resp.getBody().getReply());

        // 2. Supplied conversationId -> rethrows DataAccessException so ownership is never bypassed
        ChatRequestDTO ownedReq = new ChatRequestDTO();
        ownedReq.setConversationId(42L);
        ownedReq.setMessages(List.of(new ChatMessageDTO("user", "Continue existing chat")));
        assertThrows(DataAccessResourceFailureException.class, () -> controller.handleChat(ownedReq, auth));
    }

    @Test
    public void testListUserConversationsUsesGroupedCountsAndRetainsZeroMessageConversations() {
        // 1. Conversation with 2 messages (1 user + 1 assistant)
        StudioAiPersistenceService.PersistedTurn withMsgs = persistenceService.recordSuccessfulTurn(
                userA, null, "With Messages", "TechNova IQ",
                "Explain Shorts SEO", "Focus on first 3 seconds.",
                StudioAiIntent.SHORTS_OPTIMIZATION, "gemini-3.5-flash-lite",
                List.of(), "LEXICAL_FALLBACK", 0, 45L);

        // 2. Active conversation with 0 messages
        StudioAiConversation emptyConv = new StudioAiConversation();
        emptyConv.setUser(userA);
        emptyConv.setTitle("Empty Draft Conversation");
        emptyConv.setActive(true);
        emptyConv = conversationRepository.saveAndFlush(emptyConv);

        var summaries = persistenceService.listUserConversations(userA);
        assertEquals(2, summaries.size(), "Both populated and zero-message conversations must be returned");

        long populatedCount = summaries.stream()
                .filter(s -> s.id().equals(withMsgs.conversationId()))
                .findFirst().orElseThrow().messageCount();
        long emptyConvId = emptyConv.getId();
        long emptyCount = summaries.stream()
                .filter(s -> s.id().equals(emptyConvId))
                .findFirst().orElseThrow().messageCount();

        assertEquals(2L, populatedCount);
        assertEquals(0L, emptyCount, "Conversation with no messages must remain with messageCount=0");
    }
}
