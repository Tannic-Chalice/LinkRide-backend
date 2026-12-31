package com.linkride.backend.commute;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record FollowUpRequest(
        @NotNull(message = "Kind is required") FollowUpKind kind,
        @NotBlank(message = "Message is required")
        @Size(max = 500, message = "Keep the message under 500 characters") String message) {
}
