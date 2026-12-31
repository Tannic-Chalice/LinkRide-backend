package com.linkride.backend.account;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** The logged-in user's own details. */
@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileService profileService;

    @GetMapping
    public ProfileResponse getProfile(Authentication authentication) {
        return profileService.getProfile(UUID.fromString(authentication.getName()));
    }

    @PatchMapping
    public ProfileResponse updateProfile(
            @Valid @RequestBody ProfileUpdateRequest request, Authentication authentication) {
        return profileService.updateProfile(UUID.fromString(authentication.getName()), request);
    }
}
