package com.linkride.backend.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ProfileUpdate(@NotBlank @Size(max = 100) String fullName,
                            @NotBlank @Size(max = 16) String phoneNumber,
                            String gender,
                            // Absent leaves it as it was; empty clears it.
                            @Size(max = 100) @Pattern(regexp = "^$|^[A-Za-z0-9._-]+@[A-Za-z0-9]+$") String upiId) {
}
