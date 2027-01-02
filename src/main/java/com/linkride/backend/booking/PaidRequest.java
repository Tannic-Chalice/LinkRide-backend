package com.linkride.backend.booking;

import jakarta.validation.constraints.Pattern;

/** How the rider says they paid. Older apps send nothing at all. */
public record PaidRequest(PaymentMethod method, @Pattern(regexp = "\\d{12}") String reference) {
}
