package com.linkride.backend.safety;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TrustedContactDto(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Pattern(regexp = "\\+?[0-9][0-9 -]{5,18}", message = "Enter a phone number") String phone) {
}
