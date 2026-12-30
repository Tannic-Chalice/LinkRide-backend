package com.linkride.backend.safety;

import java.util.UUID;

/** Another passenger of the same ride. {@code bookingId} is what a report about them names. */
public record CoRider(UUID bookingId, String name) {
}
