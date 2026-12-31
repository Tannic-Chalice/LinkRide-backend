package com.linkride.backend.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ProfileUpdate(@NotBlank @Size(max = 100) String fullName,
                            @NotBlank @Size(max = 16) String phoneNumber,
                            String gender) {
}
