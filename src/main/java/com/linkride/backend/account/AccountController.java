package com.linkride.backend.account;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/account")
@RequiredArgsConstructor
public class AccountController {

    record DeleteAccountRequest(@NotBlank String password) {
    }

    record EraseRequest(@NotBlank String email, @NotBlank String password) {
    }

    private final AccountService accountService;

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@Valid @RequestBody DeleteAccountRequest request, Authentication authentication) {
        accountService.delete(UUID.fromString(authentication.getName()), request.password());
    }

    /** Open without a token: a removed student has none that works. */
    @PostMapping("/erase")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eraseRemoved(@Valid @RequestBody EraseRequest request) {
        accountService.eraseRemoved(request.email(), request.password());
    }

    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutEverywhere(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
                                 Authentication authentication) {
        accountService.logoutEverywhere(UUID.fromString(authentication.getName()),
                authorization.substring("Bearer ".length()));
    }
}
