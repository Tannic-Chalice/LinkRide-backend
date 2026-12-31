package com.linkride.backend.safety;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/admins")
@RequiredArgsConstructor
public class CollegeAdminController {

    private final CollegeAdminService admins;

    @GetMapping
    public List<AdminSummary> list(Authentication authentication) {
        return admins.list(UUID.fromString(authentication.getName()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminSummary add(@Valid @RequestBody AddAdminRequest request, Authentication authentication) {
        return admins.add(UUID.fromString(authentication.getName()), request.email(), request.owner());
    }

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID userId, Authentication authentication) {
        admins.remove(UUID.fromString(authentication.getName()), userId);
    }
}
