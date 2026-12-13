package com.technova.tagstudio.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.technova.tagstudio.dto.StudioAiConversationDTO;
import com.technova.tagstudio.model.*;
import com.technova.tagstudio.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Transactional SQL Server persistence for Studio AI conversations, messages, RAG metadata,
 * user feedback ratings, and AI usage audit logs with strict per-user ownership isolation.
 */
@Service
public class StudioAiPersistenceService {

    private static final Logger logger = LoggerFactory.getLogger(StudioAiPersistenceService.class);

    private final StudioAiConversationRepository conversationRepository;
    private final StudioAiMessageRepository messageRepository;
    private final StudioAiFeedbackRepository feedbackRepository;
    private final StudioAiAuditLogRepository auditLogRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate auditTxTemplate;

    public StudioAiPersistenceService(StudioAiConversationRepository conversationRepository,
                                      StudioAiMessageRepository messageRepository,
                                      StudioAiFeedbackRepository feedbackRepository,
                                      StudioAiAuditLogRepository auditLogRepository,
                                      UserRepository userRepository,
                                      ObjectMapper objectMapper,
                                      PlatformTransactionManager transactionManager) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.feedbackRepository = feedbackRepository;
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
        this.objectMapper = objectMapper;
        this.auditTxTemplate = new TransactionTemplate(transactionManager);
        this.auditTxTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public record PersistedTurn(Long conversationId, Long assistantMessageId) {}

    @Transactional
    public PersistedTurn recordSuccessfulTurn(User user,
                                              Long requestedConversationId,
                                              String topic,
                                              String channelName,
                                              String userPrompt,
                                              String assistantReply,
                                              StudioAiIntent intent,
                                              String modelUsed,
                                              List<String> sources,
                                              String retrievalMode,
                                              int ragChunkCount,
                                              long latencyMs) {
        User effectiveUser = resolveRecordingUser(user);
        Long convId = null;
        Long assistantMsgId = null;

        if (requestedConversationId != null && (effectiveUser == null || effectiveUser.getId() == null)) {
            throw new AccessDeniedException("Conversation not found or access denied.");
        }

        if (effectiveUser != null && effectiveUser.getId() != null) {
            StudioAiConversation conversation = resolveOrCreateOwnedConversation(
                    effectiveUser, requestedConversationId, topic, channelName, userPrompt);

            StudioAiMessage userMsg = new StudioAiMessage();
            userMsg.setConversation(conversation);
            userMsg.setRole("user");
            userMsg.setContent(userPrompt);
            userMsg.setIntent(intent != null ? intent.name() : null);
            messageRepository.save(userMsg);

            StudioAiMessage botMsg = new StudioAiMessage();
            botMsg.setConversation(conversation);
            botMsg.setRole("assistant");
            botMsg.setContent(assistantReply);
            botMsg.setIntent(intent != null ? intent.name() : null);
            botMsg.setModelUsed(modelUsed);
            botMsg.setRagSourcesJson(serializeSources(sources));
            botMsg.setRagRetrievalMode(retrievalMode != null ? retrievalMode : "NONE");
            botMsg.setRagChunkCount(Math.max(0, ragChunkCount));
            botMsg.setLatencyMs(latencyMs);
            StudioAiMessage savedBot = messageRepository.save(botMsg);

            conversation.setUpdatedAt(LocalDateTime.now());
            conversationRepository.save(conversation);

            convId = conversation.getId();
            assistantMsgId = savedBot.getId();
        }

        recordAudit(effectiveUser, convId, "CHAT_COMPLETION",
                intent != null ? intent.name() : null,
                modelUsed, ragChunkCount, "SUCCESS",
                "Studio AI turn completed in " + latencyMs + "ms (mode=" + (retrievalMode != null ? retrievalMode : "NONE") + ")");

        return new PersistedTurn(convId, assistantMsgId);
    }

    @Transactional
    public void recordFailedTurn(User user,
                                 Long conversationId,
                                 StudioAiIntent intent,
                                 String modelUsed,
                                 int ragChunkCount,
                                 String statusCodeLabel) {
        User effectiveUser = resolveRecordingUser(user);
        Long verifiedConversationId = null;
        if (conversationId != null) {
            if (effectiveUser == null || effectiveUser.getId() == null) {
                throw new AccessDeniedException("Conversation not found or access denied.");
            }
            StudioAiConversation owned = conversationRepository.findByIdAndUserId(conversationId, effectiveUser.getId())
                    .orElseThrow(() -> new AccessDeniedException("Conversation not found or access denied."));
            verifiedConversationId = owned.getId();
        }
        recordAudit(effectiveUser, verifiedConversationId, "CHAT_COMPLETION",
                intent != null ? intent.name() : null,
                modelUsed, ragChunkCount, "ERROR",
                "Studio AI request failed: " + statusCodeLabel);
    }

    @Transactional(readOnly = true)
    public List<StudioAiConversationDTO.ConversationSummary> listUserConversations(User user) {
        requireUser(user);
        List<StudioAiConversation> conversations =
                conversationRepository.findByUserIdAndActiveTrueOrderByUpdatedAtDesc(user.getId());
        if (conversations.isEmpty()) {
            return List.of();
        }
        List<Long> convIds = conversations.stream().map(StudioAiConversation::getId).toList();
        Map<Long, Long> countsByConversationId = new HashMap<>();
        for (Object[] row : messageRepository.countByConversationIds(convIds)) {
            if (row != null && row.length >= 2 && row[0] instanceof Number id && row[1] instanceof Number cnt) {
                countsByConversationId.put(id.longValue(), cnt.longValue());
            }
        }
        return conversations.stream()
                .map(c -> StudioAiConversationDTO.ConversationSummary.from(
                        c, countsByConversationId.getOrDefault(c.getId(), 0L)))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StudioAiConversationDTO.MessageView> getOwnedConversationMessages(Long conversationId, User user) {
        requireUser(user);
        StudioAiConversation conv = conversationRepository.findByIdAndUserId(conversationId, user.getId())
                .orElseThrow(() -> new AccessDeniedException("Conversation not found or access denied."));
        return messageRepository.findByConversationIdOrderByCreatedAtAsc(conv.getId())
                .stream()
                .map(StudioAiConversationDTO.MessageView::from)
                .toList();
    }

    @Transactional
    public void deleteOwnedConversation(Long conversationId, User user) {
        requireUser(user);
        StudioAiConversation conv = conversationRepository.findByIdAndUserId(conversationId, user.getId())
                .orElseThrow(() -> new AccessDeniedException("Conversation not found or access denied."));
        feedbackRepository.deleteByMessageConversationId(conv.getId());
        messageRepository.deleteByConversationId(conv.getId());
        conversationRepository.delete(conv);
        recordAudit(user, conversationId, "CONVERSATION_DELETE", null, null, 0, "SUCCESS",
                "Deleted conversation id=" + conversationId);
    }

    @Transactional
    public StudioAiConversationDTO.FeedbackView submitFeedback(Long messageId, int rating, String comment, User user) {
        requireUser(user);
        StudioAiMessage msg = messageRepository.findByIdAndOwnerUserId(messageId, user.getId())
                .orElseThrow(() -> new AccessDeniedException("Message not found or access denied."));
        if (!"assistant".equals(msg.getRole())) {
            throw new IllegalArgumentException("Feedback can only be submitted on Studio AI assistant responses.");
        }

        StudioAiFeedback feedback = feedbackRepository.findByMessageIdAndUserId(messageId, user.getId())
                .orElseGet(StudioAiFeedback::new);
        feedback.setMessage(msg);
        feedback.setUser(user);
        feedback.setRating(rating);
        feedback.setComment(comment != null && !comment.isBlank() ? comment.trim() : null);

        StudioAiFeedback saved = feedbackRepository.save(feedback);
        recordAudit(user, msg.getConversation().getId(), "FEEDBACK_SUBMIT", msg.getIntent(),
                msg.getModelUsed(), msg.getRagChunkCount(), "SUCCESS",
                "Submitted rating=" + rating + " for message id=" + messageId);
        return StudioAiConversationDTO.FeedbackView.from(saved);
    }

    @Transactional(readOnly = true)
    public List<StudioAiAuditLog> getRecentAuditLogs() {
        return auditLogRepository.findTop50ByOrderByCreatedAtDesc();
    }

    private StudioAiConversation resolveOrCreateOwnedConversation(User user,
                                                                  Long requestedConversationId,
                                                                  String topic,
                                                                  String channelName,
                                                                  String firstPrompt) {
        if (requestedConversationId != null) {
            return conversationRepository.findByIdAndUserId(requestedConversationId, user.getId())
                    .orElseThrow(() -> new AccessDeniedException("Conversation not found or access denied."));
        }
        StudioAiConversation conv = new StudioAiConversation();
        conv.setUser(user);
        String rawTitle = (topic != null && !topic.isBlank()) ? topic : firstPrompt;
        if (rawTitle == null || rawTitle.isBlank()) {
            rawTitle = "Studio AI Session";
        }
        conv.setTitle(rawTitle.length() > 180 ? rawTitle.substring(0, 177) + "..." : rawTitle);
        conv.setTopic(topic != null && !topic.isBlank() ? topic : null);
        conv.setChannelName(channelName != null && !channelName.isBlank() ? channelName : null);
        conv.setActive(true);
        return conversationRepository.save(conv);
    }

    private User resolveRecordingUser(User passedUser) {
        if (passedUser != null) {
            if (passedUser.getId() != null) {
                return userRepository.findById(passedUser.getId()).orElse(null);
            }
            if (passedUser.getEmail() != null && !passedUser.getEmail().isBlank()) {
                return userRepository.findByEmailIgnoreCase(passedUser.getEmail()).orElse(null);
            }
            return null;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken)
                && auth.getName() != null
                && !"anonymousUser".equals(auth.getName())) {
            return userRepository.findByEmailIgnoreCase(auth.getName()).orElse(null);
        }
        return null;
    }

    private void recordAudit(User user, Long conversationId, String action, String intent,
                             String modelUsed, int ragChunkCount, String status, String details) {
        Long userId = (user != null) ? user.getId() : null;
        String userEmail = (user != null) ? user.getEmail() : null;
        String trimmedDetails = (details != null && details.length() > 990) ? details.substring(0, 990) : details;
        int safeChunkCount = Math.max(0, ragChunkCount);

        Runnable writeAudit = () -> {
            try {
                auditTxTemplate.executeWithoutResult(txStatus -> {
                    StudioAiAuditLog log = new StudioAiAuditLog();
                    log.setUserId(userId);
                    log.setUserEmail(userEmail);
                    log.setConversationId(conversationId);
                    log.setAction(action);
                    log.setIntent(intent);
                    log.setModelUsed(modelUsed);
                    log.setRagChunkCount(safeChunkCount);
                    log.setStatus(status);
                    log.setDetails(trimmedDetails);
                    auditLogRepository.saveAndFlush(log);
                });
            } catch (Exception e) {
                logger.warn("[STUDIO_AI_AUDIT] Failed to record audit entry: {}", e.getMessage());
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    writeAudit.run();
                }
            });
        } else {
            writeAudit.run();
        }
    }

    private String serializeSources(List<String> sources) {
        if (sources == null || sources.isEmpty()) return null;
        try {
            List<String> fitting = new ArrayList<>(sources);
            while (!fitting.isEmpty()) {
                String json = objectMapper.writeValueAsString(fitting);
                if (json.length() <= 1990) {
                    return json;
                }
                fitting.remove(fitting.size() - 1);
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private void requireUser(User user) {
        if (user == null || user.getId() == null) {
            throw new AccessDeniedException("Authenticated user required.");
        }
    }
}
