package com.linkride.backend.account;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Forgotten passwords and unconfirmed addresses. Open and rate limited, like login. */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class PasswordResetController {

    static final String PAGE_PATH = "/api/v1/auth/reset-password";

    private final AuthEmailService authEmailService;

    public record EmailRequest(@NotBlank @Email(message = "Invalid email format") String email) {
    }

    public record NewPasswordRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 8, message = "Use at least 8 characters") String password) {
    }

    @PostMapping("/forgot-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void forgotPassword(@Valid @RequestBody EmailRequest request) {
        authEmailService.sendPasswordReset(request.email().trim());
    }

    @PostMapping("/resend-confirmation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resendConfirmation(@Valid @RequestBody EmailRequest request) {
        authEmailService.resendConfirmation(request.email().trim());
    }

    /** Where the emailed link lands. The token is in the URL fragment, so the page reads it. */
    @GetMapping(value = "/reset-password", produces = MediaType.TEXT_HTML_VALUE)
    public Resource resetPasswordPage() {
        return new ClassPathResource("pages/reset-password.html");
    }

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody NewPasswordRequest request) {
        authEmailService.setNewPassword(request.token(), request.password());
    }
}
