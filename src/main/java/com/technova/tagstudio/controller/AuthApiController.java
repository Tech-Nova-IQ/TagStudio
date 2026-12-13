package com.technova.tagstudio.controller;

import com.technova.tagstudio.dto.LoginRequestDTO;
import com.technova.tagstudio.dto.RegisterRequestDTO;
import com.technova.tagstudio.dto.ResetPasswordRequestDTO;
import com.technova.tagstudio.dto.UserProfileDTO;
import com.technova.tagstudio.model.User;
import com.technova.tagstudio.repository.UserRepository;
import com.technova.tagstudio.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthApiController {

    private final AuthService authService;
    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;

    public AuthApiController(AuthService authService,
                             AuthenticationManager authenticationManager,
                             UserRepository userRepository) {
        this.authService = authService;
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
    }

    @GetMapping("/csrf")
    public ResponseEntity<Map<String, String>> csrfToken(CsrfToken csrfToken) {
        Map<String, String> body = new LinkedHashMap<>();
        if (csrfToken != null) {
            body.put("headerName", csrfToken.getHeaderName());
            body.put("parameterName", csrfToken.getParameterName());
            body.put("token", csrfToken.getToken());
        }
        return ResponseEntity.ok(body);
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@Valid @RequestBody RegisterRequestDTO request) {
        User created = authService.registerUser(request);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "registered");
        body.put("message", "Registration successful. Please verify your email before logging in.");
        body.put("user", UserProfileDTO.fromUser(created));
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@Valid @RequestBody LoginRequestDTO request,
                                                     HttpServletRequest httpRequest) {
        try {
            Authentication auth = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(
                            request.getEmail().trim().toLowerCase(),
                            request.getPassword()
                    )
            );
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(auth);
            SecurityContextHolder.setContext(context);

            HttpSession session = httpRequest.getSession(true);
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);

            User user = userRepository.findByEmailIgnoreCase(auth.getName()).orElse(null);
            if (user != null) {
                user.setLastLogin(LocalDateTime.now());
                userRepository.save(user);
            }

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("status", "authenticated");
            body.put("user", UserProfileDTO.fromUser(user));
            return ResponseEntity.ok(body);
        } catch (AuthenticationException ex) {
            Throwable cause = ex.getCause();
            if (ex instanceof DisabledException || ex instanceof LockedException
                    || cause instanceof DisabledException || cause instanceof LockedException) {
                String msg = (ex instanceof DisabledException || ex instanceof LockedException)
                        ? ex.getMessage() : cause.getMessage();
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("status", HttpStatus.FORBIDDEN.value());
                err.put("error", "Account Restricted");
                err.put("message", msg);
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(err);
            }
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("status", HttpStatus.UNAUTHORIZED.value());
            err.put("error", "Unauthorized");
            err.put("message", "Invalid email address or password.");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(err);
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(HttpServletRequest request,
                                                      HttpServletResponse response,
                                                      Authentication authentication) {
        new SecurityContextLogoutHandler().logout(request, response, authentication);
        return ResponseEntity.ok(Map.of(
                "status", "logged_out",
                "message", "Session terminated successfully."
        ));
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileDTO> currentUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return userRepository.findByEmailIgnoreCase(authentication.getName())
                .map(user -> ResponseEntity.ok(UserProfileDTO.fromUser(user)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }

    @PostMapping("/verify-email")
    public ResponseEntity<Map<String, Object>> verifyEmail(@Valid @RequestBody TokenPayload payload) {
        AuthService.VerificationResult result = authService.verifyEmailToken(payload.token());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("verified", result.success());
        body.put("message", result.message());
        return ResponseEntity.status(result.success() ? HttpStatus.OK : HttpStatus.BAD_REQUEST).body(body);
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<Map<String, Object>> resendVerification(@Valid @RequestBody EmailPayload payload) {
        AuthService.ResendResult result = authService.resendVerificationEmail(payload.email());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sent", result.success());
        body.put("message", result.message());
        return ResponseEntity.status(result.success() ? HttpStatus.OK : HttpStatus.BAD_REQUEST).body(body);
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, Object>> forgotPassword(@Valid @RequestBody EmailPayload payload) {
        AuthService.ResendResult result = authService.requestPasswordReset(payload.email());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sent", result.success());
        body.put("message", result.message());
        return ResponseEntity.status(result.success() ? HttpStatus.OK : HttpStatus.TOO_MANY_REQUESTS).body(body);
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, Object>> resetPassword(@Valid @RequestBody ResetPasswordRequestDTO payload) {
        AuthService.VerificationResult result = authService.resetPassword(
                payload.getToken(), payload.getNewPassword(), payload.getConfirmPassword());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reset", result.success());
        body.put("message", result.message());
        return ResponseEntity.status(result.success() ? HttpStatus.OK : HttpStatus.BAD_REQUEST).body(body);
    }

    public record TokenPayload(@NotBlank(message = "Token is required") String token) {}
    public record EmailPayload(@NotBlank(message = "Email is required") @Email(message = "Invalid email format") String email) {}
}
