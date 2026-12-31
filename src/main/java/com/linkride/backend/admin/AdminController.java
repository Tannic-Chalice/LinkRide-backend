package com.linkride.backend.admin;

import com.linkride.backend.report.ReportStatus;
import com.linkride.backend.vehicle.VehicleResponseDTO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** For college staff. Every path here needs the ADMIN role (see AccountAccessInterceptor). */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

    public record RejectRequest(
            @NotBlank(message = "Say why, so the owner can fix it")
            @Size(max = 500, message = "The reason must not exceed 500 characters") String reason) {
    }

    public record CloseReportRequest(@NotNull(message = "Choose an outcome") ReportStatus outcome) {
    }

    public record SuspendRequest(
            @NotNull(message = "Choose an end date")
            @Future(message = "The end date must be in the future") OffsetDateTime until) {
    }

    /** Cars waiting for a decision, oldest first. */
    @GetMapping("/vehicles")
    public List<VehicleResponseDTO> listVehicles() {
        return adminService.listVehiclesToReview();
    }

    @PostMapping("/vehicles/{vehicleId}/approve")
    public VehicleResponseDTO approveVehicle(@PathVariable UUID vehicleId, Authentication authentication) {
        return adminService.approveVehicle(UUID.fromString(authentication.getName()), vehicleId);
    }

    @PostMapping("/vehicles/{vehicleId}/reject")
    public VehicleResponseDTO rejectVehicle(@PathVariable UUID vehicleId,
                                            @Valid @RequestBody RejectRequest request,
                                            Authentication authentication) {
        return adminService.rejectVehicle(UUID.fromString(authentication.getName()), vehicleId, request.reason());
    }

    @GetMapping("/reports")
    public List<AdminReportResponse> listReports(@RequestParam(required = false) ReportStatus status) {
        return adminService.listReports(status);
    }

    @PostMapping("/reports/{reportId}/close")
    public AdminReportResponse closeReport(@PathVariable UUID reportId,
                                           @Valid @RequestBody CloseReportRequest request,
                                           Authentication authentication) {
        return adminService.closeReport(UUID.fromString(authentication.getName()), reportId, request.outcome());
    }

    @PostMapping("/users/{userId}/suspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void suspendUser(@PathVariable UUID userId, @Valid @RequestBody SuspendRequest request) {
        adminService.suspendUser(userId, request.until());
    }

    @PostMapping("/users/{userId}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void blockUser(@PathVariable UUID userId) {
        adminService.blockUser(userId);
    }

    @PostMapping("/users/{userId}/reinstate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reinstateUser(@PathVariable UUID userId) {
        adminService.reinstateUser(userId);
    }
}
