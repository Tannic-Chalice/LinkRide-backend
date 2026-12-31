package com.linkride.backend.vehicle;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/vehicles")
@RequiredArgsConstructor
public class VehicleController {

    private final VehicleService vehicleService;

    /**
     * Registers a new vehicle for the currently authenticated user.
     *
     * <p>Security: endpoint is protected by Spring Security. The principal (user UUID)
     * is extracted inside {@link VehicleService} — never from the request body.</p>
     *
     * @param request validated vehicle registration payload
     * @return {@code 201 Created} with the persisted {@link VehicleResponseDTO}
     */
    @GetMapping("/mine")
    public List<VehicleResponseDTO> mine(Authentication authentication) {
        return vehicleService.mine(UUID.fromString(authentication.getName()));
    }

    @PutMapping("/{carId}")
    public VehicleResponseDTO update(@PathVariable UUID carId, @Valid @RequestBody VehicleRequestDTO request,
                                     Authentication authentication) {
        return vehicleService.update(UUID.fromString(authentication.getName()), carId, request);
    }

    @PostMapping
    public ResponseEntity<VehicleResponseDTO> registerVehicle(
            @Valid @RequestBody VehicleRequestDTO request) {

        VehicleResponseDTO response = vehicleService.registerVehicle(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
