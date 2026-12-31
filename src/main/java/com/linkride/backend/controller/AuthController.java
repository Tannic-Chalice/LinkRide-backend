package com.linkride.backend.controller;

import jakarta.validation.constraints.NotBlank;
import com.linkride.backend.exception.BusinessRuleViolationException;
import com.linkride.backend.college.CollegeProperties;
import com.linkride.backend.dto.AuthResponse;
import com.linkride.backend.dto.LoginRequest;
import com.linkride.backend.dto.SignupRequest;
import com.linkride.backend.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final UserService userService;
    private final CollegeProperties college;

    public AuthController(UserService userService, CollegeProperties college) {
        this.userService = userService;
        this.college = college;
    }

    @PostMapping("/signup")
    public ResponseEntity<AuthResponse> signup(@Valid @RequestBody SignupRequest request) {
        String domain = college.getEmailDomain();
        if (!domain.isBlank() && !request.getEmail().trim().toLowerCase().endsWith("@" + domain.toLowerCase())) {
            throw new BusinessRuleViolationException("COLLEGE_EMAIL_REQUIRED", "Use your @" + domain + " email.");
        }
        AuthResponse response = userService.registerUser(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        AuthResponse response = userService.loginUser(request);
        return ResponseEntity.ok(response);
    }

    public record RefreshRequest(@NotBlank(message = "Refresh token is required") String refreshToken) {
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return userService.refreshLogin(request.refreshToken());
    }
}
