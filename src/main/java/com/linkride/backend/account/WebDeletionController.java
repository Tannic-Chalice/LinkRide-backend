package com.linkride.backend.account;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Deleting an account from the website, for someone who no longer has the app.
 * Under /api/v1/auth, so it needs no login and shares that path's rate limit.
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class WebDeletionController {

    record DeleteByPasswordRequest(@NotBlank String email, @NotBlank String password) {
    }

    private final AccountService accountService;

    @PostMapping("/delete-account")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@Valid @RequestBody DeleteByPasswordRequest request) {
        accountService.deleteByPassword(request.email(), request.password());
    }
}
