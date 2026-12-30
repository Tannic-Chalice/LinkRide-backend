package com.linkride.backend.commute;

import com.linkride.backend.ride.RepeatSchedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/** Which departures a schedule asks for. All days and clock times are India's. */
public final class CommuteCalendar {

    public static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private CommuteCalendar() {
    }

    /** Departures after {@code now} and within {@code daysAhead} days of it, soonest first. */
    public static List<OffsetDateTime> departures(RepeatSchedule schedule, OffsetDateTime first,
                                                  OffsetDateTime now, int daysAhead) {
        List<OffsetDateTime> departures = new ArrayList<>();
        if (schedule.getFrequency() == null) {
            return departures;
        }
        ZonedDateTime firstInIndia = first.atZoneSameInstant(INDIA);
        LocalTime clock = firstInIndia.toLocalTime();
        LocalDate date = now.atZoneSameInstant(INDIA).toLocalDate();
        // The posted ride is the first one, so repeats start the day after it.
        if (!date.isAfter(firstInIndia.toLocalDate())) {
            date = firstInIndia.toLocalDate().plusDays(1);
        }
        OffsetDateTime horizon = now.plusDays(daysAhead);
        for (OffsetDateTime time = at(date, clock); !time.isAfter(horizon); time = at(date, clock)) {
            if (schedule.getEndDate() != null && date.isAfter(schedule.getEndDate())) {
                break;
            }
            if (time.isAfter(now) && runsOn(schedule, date.getDayOfWeek(), firstInIndia.getDayOfWeek())) {
                departures.add(time);
            }
            date = date.plusDays(1);
        }
        return departures;
    }

    private static OffsetDateTime at(LocalDate date, LocalTime clock) {
        return ZonedDateTime.of(date, clock, INDIA).toOffsetDateTime();
    }

    private static boolean runsOn(RepeatSchedule schedule, DayOfWeek day, DayOfWeek firstDay) {
        return switch (schedule.getFrequency()) {
            case DAILY -> true;
            case WEEKDAYS -> day != DayOfWeek.SATURDAY && day != DayOfWeek.SUNDAY;
            case WEEKLY -> schedule.getDaysOfWeek() == null || schedule.getDaysOfWeek().isEmpty()
                    ? day == firstDay
                    : schedule.getDaysOfWeek().contains(day);
        };
    }
}
