package com.linkride.backend.safety;

import jakarta.validation.constraints.NotNull;

public record CloseReportRequest(@NotNull ReportStatus status) {
}
