package com.linkride.backend.discovery;

import jakarta.validation.constraints.Max;
import com.linkride.backend.location.GeoPointDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * Passenger-facing trip search payload — {@code POST /api/rides/search}.
 *
 * <p>{@code maxWalkToPickupMeters}/{@code maxWalkFromDropMeters} are optional overrides of the
 * system default walking tolerance. They're validated here and consumed by corridor computation
 * — see {@code CorridorGenerationServiceImpl#resolveWalkToleranceMeters}.</p>
 */
@Data
public class TripSearchRequest {

    @NotNull(message = "Origin is required")
    @Valid
    private GeoPointDto origin;

    @NotNull(message = "Destination is required")
    @Valid
    private GeoPointDto destination;

    @NotNull(message = "Desired departure time is required")
    @Future(message = "Desired departure time must be in the future")
    private OffsetDateTime desiredDepartureTime;

    @NotNull(message = "Passenger count is required")
    @Min(value = 1, message = "Passenger count must be at least 1")
    private Integer passengerCount;

    /** How many minutes either side of the chosen time a pickup may be. */
    @Min(value = 0, message = "Time tolerance must not be negative")
    @Max(value = 1440, message = "Time tolerance must be at most a day")
    private Integer timeToleranceMinutes;

    @Min(value = 0, message = "Max walk to pickup must not be negative")
    private Integer maxWalkToPickupMeters;

    @Min(value = 0, message = "Max walk from drop must not be negative")
    private Integer maxWalkFromDropMeters;

    /** Set by apps that can show a meeting point. Without it only rides within a walk are offered. */
    private Boolean meetingPoints;
}
