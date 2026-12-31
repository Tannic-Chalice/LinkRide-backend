package com.linkride.backend.safety;

import com.linkride.backend.vehicle.VehicleResponseDTO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/vehicles")
@RequiredArgsConstructor
public class AdminVehicleController {

    private final VehicleApprovalService approvals;

    @GetMapping
    public List<VehicleResponseDTO> pending(Authentication authentication) {
        return approvals.pending(UUID.fromString(authentication.getName()));
    }

    @PostMapping("/{carId}/approve")
    public VehicleResponseDTO approve(@PathVariable UUID carId,
                                      @RequestParam(defaultValue = "false") boolean onlyIfPending,
                                      Authentication authentication) {
        return approvals.approve(UUID.fromString(authentication.getName()), carId, onlyIfPending);
    }

    @PostMapping("/{carId}/reject")
    public VehicleResponseDTO reject(@PathVariable UUID carId, @Valid @RequestBody RejectRequest request,
                                     @RequestParam(defaultValue = "false") boolean onlyIfPending,
                                     Authentication authentication) {
        return approvals.reject(UUID.fromString(authentication.getName()), carId, request.reason(), onlyIfPending);
    }
}
