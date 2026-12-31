package com.linkride.backend.controller;

import com.linkride.backend.account.SupabaseAccounts;
import com.linkride.backend.dto.AuthResponse;
import com.linkride.backend.dto.EmailRequest;
import com.linkride.backend.dto.RefreshRequest;
import com.linkride.backend.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class SessionController {

    private final UserService userService;
    private final SupabaseAccounts supabase;

    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return userService.refreshLogin(request.refreshToken());
    }

    @PostMapping("/resend-confirmation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resend(@Valid @RequestBody EmailRequest request) {
        supabase.resendConfirmation(request.email());
    }
}
