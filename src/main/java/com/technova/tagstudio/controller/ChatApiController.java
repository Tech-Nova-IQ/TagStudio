package com.technova.tagstudio.controller;

import com.technova.tagstudio.dto.ChatRequestDTO;
import com.technova.tagstudio.dto.ChatResponseDTO;
import com.technova.tagstudio.model.User;
import com.technova.tagstudio.repository.UserRepository;
import com.technova.tagstudio.service.ChatService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/chat")
public class ChatApiController {

    private static final Logger logger = LoggerFactory.getLogger(ChatApiController.class);

    private final ChatService chatService;
    private final UserRepository userRepository;

    public ChatApiController(ChatService chatService, UserRepository userRepository) {
        this.chatService = chatService;
        this.userRepository = userRepository;
    }

    @PostMapping
    public ResponseEntity<ChatResponseDTO> handleChat(@Valid @RequestBody ChatRequestDTO request,
                                                      Authentication authentication) {
        logger.info("REST chat request received");
        User authenticatedUser = null;
        if (authentication != null && authentication.isAuthenticated()
                && !"anonymousUser".equals(authentication.getName())) {
            try {
                authenticatedUser = userRepository.findByEmailIgnoreCase(authentication.getName()).orElse(null);
            } catch (DataAccessException e) {
                if (request.getConversationId() != null) {
                    throw e;
                }
                logger.warn("[CHAT_API] User lookup unavailable; proceeding with stateless chat reply: {}", e.getMessage());
            }
        }
        ChatResponseDTO response = chatService.processChat(request, authenticatedUser);
        return ResponseEntity.ok(response);
    }
}
