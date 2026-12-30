package com.linkride.backend.operator;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;

/** A college and its campus. {@code staffEmailDomains} left out means none, or unchanged when correcting. */
public record CollegeRequest(
        @NotBlank @Size(max = 150) String name,
        @NotBlank String emailDomain,
        @NotNull @DecimalMin("-90") @DecimalMax("90") Double campusLat,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double campusLng,
        @Size(max = 10) Set<@NotBlank String> staffEmailDomains) {
}
