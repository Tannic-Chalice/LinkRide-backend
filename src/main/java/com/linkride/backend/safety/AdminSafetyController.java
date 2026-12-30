package com.linkride.backend.safety;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminSafetyController {

    private final SosService sos;

    public record SafetyContactRequest(@NotBlank @Email @Size(max = 255) String email) {
    }

    @GetMapping("/safety-contact")
    public Map<String, String> safetyContact(Authentication authentication) {
        // singletonMap, not Map.of: the address is null until someone sets it.
        return Collections.singletonMap("email", sos.safetyContact(adminId(authentication)));
    }

    @PutMapping("/safety-contact")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setSafetyContact(@Valid @RequestBody SafetyContactRequest request, Authentication authentication) {
        sos.setSafetyContact(adminId(authentication), request.email());
    }

    @GetMapping("/sos")
    public List<SosEventView> events(Authentication authentication) {
        return sos.list(adminId(authentication));
    }

    private static UUID adminId(Authentication authentication) {
        return UUID.fromString(authentication.getName());
    }
}
