package com.linkride.backend.safety;

import java.util.UUID;

public record AdminSummary(UUID userId, String name, String email, boolean owner) {
}
