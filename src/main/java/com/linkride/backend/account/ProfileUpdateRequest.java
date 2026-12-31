package com.linkride.backend.account;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ProfileUpdateRequest {

    @NotBlank(message = "Name is required")
    @Size(max = 100, message = "Name must not exceed 100 characters")
    private String fullName;

    @NotBlank(message = "Phone number is required")
    @Pattern(regexp = "^\\+?[0-9 ]{10,16}$", message = "Enter a valid phone number")
    private String phoneNumber;

    @Size(max = 30, message = "Gender must not exceed 30 characters")
    private String gender;
}
