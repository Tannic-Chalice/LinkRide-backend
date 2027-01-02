package com.linkride.backend.vehicle;

import com.linkride.backend.entity.Vehicle;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Data;

import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@Builder
public class VehicleResponseDTO {

    private UUID carId;
    private UUID ownerId;
    private String ownerName;
    /** Only filled in for the college admin's approval queue: riders must never see it. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private String ownerEmail;
    private String numberPlate;
    private String carMake;
    private String carModel;
    private String colour;
    private Integer noOfSeats;
    private Boolean hasAc;
    private Boolean isVerified;
    private String rejectionReason;
    /** PENDING, APPROVED or REJECTED. */
    private String reviewStatus;
    private OffsetDateTime createdAt;

    /** The picture of this make and model in S3, or null when there is none. */
    private String assetUrl;

    // ─── Static factory ───────────────────────────────────────────────────────

    public static VehicleResponseDTO from(Vehicle vehicle) {
        String assetUrl = CarImages.urlFor(vehicle.getCarMake(), vehicle.getCarModel());

        return VehicleResponseDTO.builder()
                .carId(vehicle.getCarId())
                .ownerId(vehicle.getOwner().getId())
                .ownerName(vehicle.getOwner().getFullName())
                .numberPlate(vehicle.getNumberPlate())
                .carMake(vehicle.getCarMake())
                .carModel(vehicle.getCarModel())
                .colour(vehicle.getColour())
                .noOfSeats(vehicle.getNoOfSeats())
                .hasAc(vehicle.getHasAc())
                .isVerified(vehicle.getIsVerified())
                .rejectionReason(vehicle.getRejectionReason())
                .reviewStatus(Boolean.TRUE.equals(vehicle.getIsVerified()) ? "APPROVED"
                        : vehicle.getRejectionReason() != null ? "REJECTED" : "PENDING")
                .createdAt(vehicle.getCreatedAt())
                .assetUrl(assetUrl)
                .build();
    }
}
