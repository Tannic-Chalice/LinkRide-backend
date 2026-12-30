package com.linkride.backend.safety;

import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

public record SuspendRequest(@NotNull OffsetDateTime until) {
}
