package com.linkride.backend.safety;

import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.repository.VehicleRepository;
import com.linkride.backend.vehicle.VehicleResponseDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

/** A college approves its own students' vehicles; only an approved one can be used to post rides. */
@Service
@RequiredArgsConstructor
public class VehicleApprovalService {

    private final AdminAccess adminAccess;
    private final VehicleRepository vehicleRepository;
    private final AdminLog adminLog;

    @Transactional(readOnly = true)
    public List<VehicleResponseDTO> pending(UUID adminId) {
        return vehicleRepository.findPendingForCollege(adminAccess.collegeOf(adminId)).stream()
                .map(vehicle -> {
                    VehicleResponseDTO car = VehicleResponseDTO.from(vehicle);
                    car.setOwnerEmail(vehicle.getOwner().getCollegeEmail());
                    return car;
                })
                .toList();
    }

    @Transactional
    public VehicleResponseDTO approve(UUID adminId, UUID carId) {
        Vehicle vehicle = ownCollegeVehicle(adminId, carId);
        vehicle.setIsVerified(true);
        vehicle.setRejectionReason(null);
        log(adminId, vehicle, AdminActionType.VEHICLE_APPROVED, null);
        return VehicleResponseDTO.from(vehicle);
    }

    @Transactional
    public VehicleResponseDTO reject(UUID adminId, UUID carId, String reason) {
        Vehicle vehicle = ownCollegeVehicle(adminId, carId);
        vehicle.setIsVerified(false);
        vehicle.setRejectionReason(reason);
        log(adminId, vehicle, AdminActionType.VEHICLE_REJECTED, reason);
        return VehicleResponseDTO.from(vehicle);
    }

    private void log(UUID adminId, Vehicle vehicle, AdminActionType action, String detail) {
        adminLog.record(vehicle.getOwner().getCollege().getCollegeId(), adminId, action, vehicle.getCarId(),
                vehicle.getOwner().getId(), detail);
    }

    private Vehicle ownCollegeVehicle(UUID adminId, UUID carId) {
        UUID collegeId = adminAccess.collegeOf(adminId);
        return vehicleRepository.findById(carId)
                .filter(v -> v.getOwner().getCollege() != null
                        && collegeId.equals(v.getOwner().getCollege().getCollegeId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found"));
    }
}
