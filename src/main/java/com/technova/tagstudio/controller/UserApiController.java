package com.technova.tagstudio.controller;

import com.technova.tagstudio.dto.UserProfileDTO;
import com.technova.tagstudio.model.AccountStatus;
import com.technova.tagstudio.model.User;
import com.technova.tagstudio.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/user")
public class UserApiController {

    private final UserRepository userRepository;

    public UserApiController(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @GetMapping("/profile")
    public ResponseEntity<UserProfileDTO> getProfile(Authentication authentication) {
        User user = resolveActiveUser(authentication);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return ResponseEntity.ok(UserProfileDTO.fromUser(user));
    }

    @GetMapping("/dashboard")
    public ResponseEntity<Map<String, Object>> getDashboard(Authentication authentication) {
        User user = resolveActiveUser(authentication);
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("user", UserProfileDTO.fromUser(user));
        payload.put("canAccessAdmin", user.getRole().name().equals("ROLE_ADMIN"));
        return ResponseEntity.ok(payload);
    }

    private User resolveActiveUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .filter(u -> u.getAccountStatus() == AccountStatus.ACTIVE)
                .orElse(null);
    }
}
