package com.linkride.backend.report;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.UUID;

@Data
public class ReportRequest {

    @NotNull(message = "Choose what happened")
    private ReportReason reason;

    @Size(max = 2000, message = "Details must not exceed 2000 characters")
    private String details;

    /** The ride it happened on. The other person on this booking is the one being reported. */
    private UUID bookingId;
}
