package com.technova.tagstudio.controller;

import com.technova.tagstudio.dto.AdminUserViewDTO;
import com.technova.tagstudio.dto.DashboardStatsDTO;
import com.technova.tagstudio.model.AccountStatus;
import com.technova.tagstudio.model.AdminAuditLog;
import com.technova.tagstudio.model.User;
import com.technova.tagstudio.repository.UserRepository;
import com.technova.tagstudio.service.AdminService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAuthority('ROLE_ADMIN')")
public class AdminApiController {

    private final AdminService adminService;
    private final UserRepository userRepository;

    public AdminApiController(AdminService adminService, UserRepository userRepository) {
        this.adminService = adminService;
        this.userRepository = userRepository;
    }

    @GetMapping("/dashboard")
    public ResponseEntity<DashboardStatsDTO> getDashboardStats() {
        return ResponseEntity.ok(adminService.getDashboardStats());
    }

    @GetMapping("/users")
    public ResponseEntity<List<AdminUserViewDTO>> searchUsers(
            @RequestParam(value = "query", required = false) String query,
            @RequestParam(value = "status", required = false) AccountStatus status) {
        return ResponseEntity.ok(adminService.searchUsers(query, status));
    }

    @PostMapping("/users/{id}/activate")
    public ResponseEntity<Map<String, String>> activateUser(@PathVariable("id") Long id, Authentication authentication) {
        adminService.activateUser(id, resolveAdmin(authentication));
        return ResponseEntity.ok(Map.of("status", "activated", "message", "User account activated successfully."));
    }

    @PostMapping("/users/{id}/disable")
    public ResponseEntity<Map<String, String>> disableUser(@PathVariable("id") Long id, Authentication authentication) {
        adminService.disableUser(id, resolveAdmin(authentication));
        return ResponseEntity.ok(Map.of("status", "disabled", "message", "User account disabled successfully."));
    }

    @PostMapping("/users/{id}/lock")
    public ResponseEntity<Map<String, String>> lockUser(@PathVariable("id") Long id, Authentication authentication) {
        adminService.lockUser(id, resolveAdmin(authentication));
        return ResponseEntity.ok(Map.of("status", "locked", "message", "User account locked successfully."));
    }

    @PostMapping("/users/{id}/unlock")
    public ResponseEntity<Map<String, String>> unlockUser(@PathVariable("id") Long id, Authentication authentication) {
        adminService.unlockUser(id, resolveAdmin(authentication));
        return ResponseEntity.ok(Map.of("status", "unlocked", "message", "User account unlocked successfully."));
    }

    @PostMapping("/users/{id}/promote")
    public ResponseEntity<Map<String, String>> promoteUser(@PathVariable("id") Long id, Authentication authentication) {
        adminService.promoteToAdmin(id, resolveAdmin(authentication));
        return ResponseEntity.ok(Map.of("status", "promoted", "message", "User promoted to Administrator."));
    }

    @PostMapping("/users/{id}/demote")
    public ResponseEntity<Map<String, String>> demoteUser(@PathVariable("id") Long id, Authentication authentication) {
        adminService.demoteToUser(id, resolveAdmin(authentication));
        return ResponseEntity.ok(Map.of("status", "demoted", "message", "Administrator demoted to User."));
    }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<Map<String, String>> deleteUser(@PathVariable("id") Long id, Authentication authentication) {
        adminService.deleteUser(id, resolveAdmin(authentication));
        return ResponseEntity.ok(Map.of("status", "deleted", "message", "User deleted permanently."));
    }

    @GetMapping("/audit-logs")
    public ResponseEntity<List<AdminAuditLog>> getAuditLogs() {
        return ResponseEntity.ok(adminService.getRecentAuditLogs());
    }

    private User resolveAdmin(Authentication authentication) {
        if (authentication == null) return null;
        return userRepository.findByEmailIgnoreCase(authentication.getName()).orElse(null);
    }
}
