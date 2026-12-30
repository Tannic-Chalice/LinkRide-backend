package com.linkride.backend.operator;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** The last day of the licence. */
public record LicenceRequest(@NotNull LocalDate endsOn) {
}
