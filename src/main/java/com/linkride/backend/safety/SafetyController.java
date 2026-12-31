package com.linkride.backend.safety;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Rider safety for students, plus the public page behind a trip link. */
@RestController
@RequiredArgsConstructor
public class SafetyController {

    private static final String TRIP_LINKS = "/api/v1/trip-links/";

    private final SafetyProfileService profile;
    private final TripLinkService tripLinks;
    private final SosService sos;
    private final ReportService reports;

    public record GenderRequest(@NotBlank String gender) {
    }

    @GetMapping("/api/v1/safety/trusted-contact")
    public TrustedContactDto trustedContact(Authentication authentication) {
        return profile.trustedContact(userId(authentication));
    }

    @PutMapping("/api/v1/safety/trusted-contact")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setTrustedContact(@Valid @RequestBody TrustedContactDto request, Authentication authentication) {
        profile.setTrustedContact(userId(authentication), request);
    }

    @DeleteMapping("/api/v1/safety/trusted-contact")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeTrustedContact(Authentication authentication) {
        profile.removeTrustedContact(userId(authentication));
    }

    @PutMapping("/api/v1/safety/gender")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setGender(@Valid @RequestBody GenderRequest request, Authentication authentication) {
        profile.setGender(userId(authentication), request.gender());
    }

    @PostMapping("/api/v1/rides/{rideId}/trip-link")
    public Map<String, String> tripLink(@PathVariable UUID rideId, Authentication authentication) {
        String token = tripLinks.create(userId(authentication), rideId);
        return Map.of("token", token, "path", TRIP_LINKS + token);
    }

    @DeleteMapping("/api/v1/rides/{rideId}/trip-link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeTripLink(@PathVariable UUID rideId, Authentication authentication) {
        tripLinks.revoke(userId(authentication), rideId);
    }

    /** No login: the token is the permission. */
    @GetMapping(TRIP_LINKS + "{token}")
    public SharedTrip sharedTrip(@PathVariable String token) {
        return tripLinks.view(token);
    }

    @PostMapping("/api/v1/rides/{rideId}/sos")
    @ResponseStatus(HttpStatus.CREATED)
    public SosReceipt sos(@PathVariable UUID rideId, @RequestBody(required = false) SosRequest request,
                          Authentication authentication) {
        return sos.raise(userId(authentication), rideId, request);
    }

    @GetMapping("/api/v1/rides/{rideId}/co-riders")
    public List<CoRider> coRiders(@PathVariable UUID rideId, Authentication authentication) {
        return reports.coRiders(userId(authentication), rideId);
    }

    private static UUID userId(Authentication authentication) {
        return UUID.fromString(authentication.getName());
    }
}
