package com.linkride.backend.operator;

import jakarta.validation.constraints.NotBlank;

public record AdminRequest(@NotBlank String email) {
}
