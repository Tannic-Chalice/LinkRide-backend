package com.linkride.backend.safety;

import java.time.OffsetDateTime;
import java.util.UUID;

public record LogEntry(UUID actionId, AdminActionType action, UUID adminId, String adminName, UUID targetId,
                       UUID subjectId, String subjectName, String detail, OffsetDateTime createdAt) {
}
