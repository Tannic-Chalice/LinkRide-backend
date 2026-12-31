package com.linkride.backend.commute;

import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A driver's own schedules. A schedule is known by the id of the ride it was posted with. */
@Service
@RequiredArgsConstructor
public class ScheduleService {

    private final CommuteRepository commutes;
    private final SchedulePauseRepository pauses;
    private final RideRepository rides;
    private final RideService rideService;

    @Transactional(readOnly = true)
    public List<ScheduleView> mine(UUID driverId) {
        LocalDate today = LocalDate.now(CommuteCalendar.INDIA);
        return commutes.findScheduleIdsOf(driverId).stream()
                .map(id -> rides.findById(id).orElseThrow())
                .filter(ride -> ride.getRepeatSchedule().getEndDate() == null
                        || !ride.getRepeatSchedule().getEndDate().isBefore(today))
                .map(this::view)
                .toList();
    }

    /** Also cancels the rides already posted for those days, which tells their riders. */
    @Transactional
    public ScheduleView.Pause pause(UUID driverId, UUID scheduleId, PauseRequest request) {
        commutes.lockDriver(driverId);
        requireOwn(driverId, scheduleId);
        if (request.to().isBefore(request.from())) {
            throw new IllegalArgumentException("The pause must not end before it starts");
        }
        if (request.to().isBefore(LocalDate.now(CommuteCalendar.INDIA))) {
            throw new IllegalArgumentException("The pause is already over");
        }
        SchedulePause pause = new SchedulePause();
        pause.setSeriesRideId(scheduleId);
        pause.setFromDate(request.from());
        pause.setToDate(request.to());
        SchedulePause saved = pauses.save(pause);

        List<UUID> paused = commutes.findUpcomingRideIds(scheduleId).stream()
                .filter(id -> saved.covers(rides.findById(id).orElseThrow()
                        .getDepartureTime().atZoneSameInstant(CommuteCalendar.INDIA).toLocalDate()))
                .toList();
        paused.forEach(id -> rideService.cancelRide(driverId, id));
        return view(saved);
    }

    /** Days not yet dealt with come back. A ride the pause cancelled stays cancelled. */
    @Transactional
    public void unpause(UUID driverId, UUID scheduleId, UUID pauseId) {
        commutes.lockDriver(driverId);
        requireOwn(driverId, scheduleId);
        SchedulePause pause = pauses.findById(pauseId)
                .filter(p -> p.getSeriesRideId().equals(scheduleId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pause not found"));
        pauses.delete(pause);
    }

    /** No more rides are posted. Those already posted stay; the driver cancels them one by one. */
    @Transactional
    public void stop(UUID driverId, UUID scheduleId) {
        commutes.lockDriver(driverId);
        requireOwn(driverId, scheduleId);
        commutes.stop(scheduleId);
    }

    private void requireOwn(UUID driverId, UUID scheduleId) {
        rides.findById(scheduleId)
                .filter(ride -> ride.getDriver().getId().equals(driverId))
                .filter(ride -> ride.getRepeatSchedule() != null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Schedule not found"));
    }

    private ScheduleView view(Ride first) {
        return new ScheduleView(first.getRideId(),
                GeoPoints.toDto(first.getPickup()),
                GeoPoints.toDto(first.getDestination()),
                first.getDepartureTime().atZoneSameInstant(CommuteCalendar.INDIA).toLocalTime(),
                first.getOfferedSeats(),
                first.getRepeatSchedule(),
                pauses.findBySeriesRideIdOrderByFromDate(first.getRideId()).stream()
                        .map(ScheduleService::view)
                        .toList());
    }

    private static ScheduleView.Pause view(SchedulePause pause) {
        return new ScheduleView.Pause(pause.getPauseId(), pause.getFromDate(), pause.getToDate());
    }
}
