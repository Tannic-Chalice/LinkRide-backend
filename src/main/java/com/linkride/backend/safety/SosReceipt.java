package com.linkride.backend.safety;

import java.time.OffsetDateTime;
import java.util.UUID;

/** {@code peopleAlerted} is the number of LinkRide accounts told; zero means nobody was. */
public record SosReceipt(UUID sosId, OffsetDateTime createdAt, int peopleAlerted) {
}
