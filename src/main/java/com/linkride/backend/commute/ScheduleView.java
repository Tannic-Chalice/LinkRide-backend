package com.linkride.backend.commute;

import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.ride.RepeatSchedule;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** {@code departureTime} is India's clock. */
public record ScheduleView(
        UUID scheduleId,
        GeoPointDto pickup,
        GeoPointDto destination,
        LocalTime departureTime,
        Integer offeredSeats,
        RepeatSchedule repeatSchedule,
        List<Pause> pauses) {

    public record Pause(UUID pauseId, LocalDate from, LocalDate to) {
    }
}
