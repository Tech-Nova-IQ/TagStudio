package com.technova.tagstudio.controller;

import com.technova.tagstudio.dto.StudioAiConversationDTO;
import com.technova.tagstudio.model.StudioAiAuditLog;
import com.technova.tagstudio.model.User;
import com.technova.tagstudio.repository.UserRepository;
import com.technova.tagstudio.service.StudioAiPersistenceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Authenticated, user-isolated REST APIs for Studio AI persistent conversations,
 * message history, response feedback ratings, and admin AI audit logs.
 */
@RestController
@RequestMapping("/api/chat")
public class StudioAiConversationApiController {

    private final StudioAiPersistenceService persistenceService;
    private final UserRepository userRepository;

    public StudioAiConversationApiController(StudioAiPersistenceService persistenceService,
                                             UserRepository userRepository) {
        this.persistenceService = persistenceService;
        this.userRepository = userRepository;
    }

    @GetMapping("/conversations")
    public ResponseEntity<List<StudioAiConversationDTO.ConversationSummary>> listConversations(Authentication authentication) {
        User user = requireAuthenticatedUser(authentication);
        return ResponseEntity.ok(persistenceService.listUserConversations(user));
    }

    @GetMapping("/conversations/{id}/messages")
    public ResponseEntity<List<StudioAiConversationDTO.MessageView>> getMessages(@PathVariable("id") Long id,
                                                                                 Authentication authentication) {
        User user = requireAuthenticatedUser(authentication);
        return ResponseEntity.ok(persistenceService.getOwnedConversationMessages(id, user));
    }

    @DeleteMapping("/conversations/{id}")
    public ResponseEntity<Map<String, String>> deleteConversation(@PathVariable("id") Long id,
                                                                  Authentication authentication) {
        User user = requireAuthenticatedUser(authentication);
        persistenceService.deleteOwnedConversation(id, user);
        return ResponseEntity.ok(Map.of("status", "deleted", "message", "Conversation deleted."));
    }

    @PostMapping("/messages/{messageId}/feedback")
    public ResponseEntity<StudioAiConversationDTO.FeedbackView> submitFeedback(
            @PathVariable("messageId") Long messageId,
            @Valid @RequestBody StudioAiConversationDTO.FeedbackRequest request,
            Authentication authentication) {
        User user = requireAuthenticatedUser(authentication);
        StudioAiConversationDTO.FeedbackView view = persistenceService.submitFeedback(
                messageId, request.rating(), request.comment(), user);
        return ResponseEntity.status(HttpStatus.CREATED).body(view);
    }

    @GetMapping("/audit-logs")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<List<StudioAiAuditLog>> getStudioAiAuditLogs() {
        return ResponseEntity.ok(persistenceService.getRecentAuditLogs());
    }

    private User requireAuthenticatedUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Authentication required.");
        }
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new AccessDeniedException("Authenticated user record not found."));
    }
}
