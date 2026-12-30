package com.linkride.backend.safety;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AnnouncementRequest(@NotBlank @Size(max = 100) String title, @NotBlank @Size(max = 1000) String body) {
}
