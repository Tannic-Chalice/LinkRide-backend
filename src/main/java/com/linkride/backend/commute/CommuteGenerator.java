package com.linkride.backend.commute;

import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideCreateRequest;
import com.linkride.backend.ride.RidePreferencesDto;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideService;
import com.linkride.backend.ride.RideWaypointRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Posts the coming rides of every schedule. Each date is claimed in {@code schedule_occurrences} in the
 * same transaction that creates its ride, so running twice or restarting posts nothing twice, and a
 * refused or failed date is tried again next time.
 */
@Slf4j
@Component
public class CommuteGenerator {

    private final CommuteRepository commutes;
    private final SchedulePauseRepository pauses;
    private final RideRepository rides;
    private final RideWaypointRepository waypoints;
    private final RideService rideService;
    private final TransactionTemplate transaction;
    private final int daysAhead;

    public CommuteGenerator(CommuteRepository commutes, SchedulePauseRepository pauses, RideRepository rides,
                            RideWaypointRepository waypoints, RideService rideService,
                            TransactionTemplate transaction,
                            @Value("${linkride.commute.days-ahead:3}") int daysAhead) {
        this.commutes = commutes;
        this.pauses = pauses;
        this.rides = rides;
        this.waypoints = waypoints;
        this.rideService = rideService;
        this.transaction = transaction;
        this.daysAhead = daysAhead;
    }

    /** Returns how many rides were posted. */
    public int generate(OffsetDateTime now) {
        int posted = 0;
        for (UUID scheduleId : commutes.findScheduleIds()) {
            List<OffsetDateTime> departures;
            try {
                departures = transaction.execute(tx -> wanted(scheduleId, now));
            } catch (RuntimeException e) {
                log.warn("Schedule {} could not be read: {}", scheduleId, e.getMessage());
                continue;
            }
            for (OffsetDateTime departure : departures) {
                try {
                    if (transaction.execute(tx -> post(scheduleId, departure))) {
                        posted++;
                    }
                } catch (RuntimeException e) {
                    // The driver may not post this ride today (or something broke); others still should.
                    log.warn("Schedule {} did not post its ride at {}: {}", scheduleId, departure, e.getMessage());
                }
            }
        }
        return posted;
    }

    private List<OffsetDateTime> wanted(UUID scheduleId, OffsetDateTime now) {
        return rides.findById(scheduleId)
                .filter(ride -> ride.getRepeatSchedule() != null)
                .map(ride -> CommuteCalendar.departures(
                        ride.getRepeatSchedule(), ride.getDepartureTime(), now, daysAhead))
                .orElse(List.of());
    }

    private boolean post(UUID scheduleId, OffsetDateTime departure) {
        Ride first = rides.findById(scheduleId).orElseThrow();
        UUID driverId = first.getDriver().getId();
        // Then read again: the driver may have paused or stopped while we waited.
        commutes.lockDriver(driverId);
        LocalDate date = departure.atZoneSameInstant(CommuteCalendar.INDIA).toLocalDate();
        if (!commutes.isRunning(scheduleId) || first.getDriver().getDeletedAt() != null
                || pauses.findBySeriesRideIdOrderByFromDate(scheduleId).stream().anyMatch(p -> p.covers(date))
                || commutes.claim(scheduleId, date) == 0
                || commutes.hasRideAt(driverId, departure)) {
            return false;
        }
        // The same call as posting by hand, so the same checks apply.
        commutes.recordRide(scheduleId, date, rideService.createRide(driverId, request(first, departure)).getRideId());
        return true;
    }

    private RideCreateRequest request(Ride first, OffsetDateTime departure) {
        RidePreferencesDto preferences = new RidePreferencesDto();
        preferences.setQuietRide(first.getQuietRide());
        preferences.setAc(first.getAcPreference());
        preferences.setTrunkSpace(first.getTrunkSpace());

        RideCreateRequest request = new RideCreateRequest();
        request.setPickup(GeoPoints.toDto(first.getPickup()));
        request.setDestination(GeoPoints.toDto(first.getDestination()));
        request.setWaypoints(waypoints.findByRide_RideIdOrderBySequenceAsc(first.getRideId()).stream()
                .map(waypoint -> GeoPoints.toDto(waypoint.getLocation()))
                .toList());
        request.setDepartureTime(departure);
        request.setOfferedSeats(first.getOfferedSeats());
        request.setSameGenderOnly(first.isSameGenderOnly());
        request.setMaxDetourMinutes(first.getMaxDetourMinutes());
        request.setPreferences(preferences);
        return request;
    }
}
