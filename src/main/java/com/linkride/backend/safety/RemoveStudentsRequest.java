package com.linkride.backend.safety;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record RemoveStudentsRequest(@NotEmpty @Size(max = 1000) List<@NotBlank String> emails) {
}
