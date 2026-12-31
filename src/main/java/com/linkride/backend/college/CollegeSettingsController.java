package com.linkride.backend.college;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/college/settings")
@RequiredArgsConstructor
public class CollegeSettingsController {

    private final CollegeSettingsService settings;

    @GetMapping
    public CollegeSettingsResponse get(Authentication authentication) {
        return settings.get(UUID.fromString(authentication.getName()));
    }

    @PutMapping
    public CollegeSettingsResponse update(@Valid @RequestBody CollegeSettingsRequest request,
                                          Authentication authentication) {
        return settings.update(UUID.fromString(authentication.getName()), request);
    }
}
