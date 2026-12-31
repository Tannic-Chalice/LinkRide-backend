package com.linkride.backend.safety;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ReportSummary(UUID reportId, ReportStatus status, UUID reporterId, String reporterName,
                            UUID reportedId, String reportedName, OffsetDateTime createdAt) {
}
