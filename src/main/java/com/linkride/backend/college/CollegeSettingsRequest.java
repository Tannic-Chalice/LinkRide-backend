package com.linkride.backend.college;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/** The whole of a college's settings. A null radius or fare rate means the default. */
public record CollegeSettingsRequest(
        @NotNull @Size(max = 20) List<@NotNull @Valid Gate> campusGates,
        @DecimalMin("100") @DecimalMax("3000") Double radiusMeters,
        @NotNull @Size(max = 10) Set<@NotBlank String> staffEmailDomains,
        @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal fareCostPerKm,
        @NotNull Boolean staffAllowed) {

    public record Gate(
            @NotBlank @Size(max = 100) String name,
            @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude) {
    }
}
