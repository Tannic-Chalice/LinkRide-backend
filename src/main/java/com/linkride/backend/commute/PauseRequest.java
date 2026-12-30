package com.linkride.backend.commute;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record PauseRequest(
        @NotNull(message = "From date is required") LocalDate from,
        @NotNull(message = "To date is required") LocalDate to) {
}
