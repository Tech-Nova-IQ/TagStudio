package com.technova.tagstudio.dto;

import com.technova.tagstudio.model.AccountStatus;
import com.technova.tagstudio.model.Role;
import com.technova.tagstudio.model.User;

import java.time.LocalDateTime;

/**
 * Safe user profile projection for REST APIs and views (never exposes passwordHash).
 */
public class UserProfileDTO {

    private Long id;
    private String fullName;
    private String email;
    private Role role;
    private AccountStatus accountStatus;
    private boolean emailVerified;
    private LocalDateTime createdAt;
    private LocalDateTime lastLogin;

    public static UserProfileDTO fromUser(User user) {
        if (user == null) return null;
        UserProfileDTO dto = new UserProfileDTO();
        dto.id = user.getId();
        dto.fullName = user.getFullName();
        dto.email = user.getEmail();
        dto.role = user.getRole();
        dto.accountStatus = user.getAccountStatus();
        dto.emailVerified = user.isEmailVerified();
        dto.createdAt = user.getCreatedAt();
        dto.lastLogin = user.getLastLogin();
        return dto;
    }

    public Long getId() { return id; }
    public String getFullName() { return fullName; }
    public String getEmail() { return email; }
    public Role getRole() { return role; }
    public AccountStatus getAccountStatus() { return accountStatus; }
    public boolean isEmailVerified() { return emailVerified; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getLastLogin() { return lastLogin; }
}
