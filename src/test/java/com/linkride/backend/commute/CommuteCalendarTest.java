package com.linkride.backend.commute;

import com.linkride.backend.ride.RepeatFrequency;
import com.linkride.backend.ride.RepeatSchedule;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CommuteCalendarTest {

    /** Monday 4 January 2027, 08:30 in India. */
    private static final OffsetDateTime FIRST = OffsetDateTime.parse("2027-01-04T08:30:00+05:30");

    private static RepeatSchedule schedule(RepeatFrequency frequency, DayOfWeek... days) {
        RepeatSchedule schedule = new RepeatSchedule();
        schedule.setFrequency(frequency);
        schedule.setDaysOfWeek(days.length == 0 ? null : List.of(days));
        return schedule;
    }

    private static List<String> departures(RepeatSchedule schedule, String now, int daysAhead) {
        return CommuteCalendar.departures(schedule, FIRST, OffsetDateTime.parse(now), daysAhead).stream()
                .map(time -> time.atZoneSameInstant(CommuteCalendar.INDIA).toLocalDateTime().toString())
                .toList();
    }

    @Test
    void daily_keepsIndiasClockTime_andStaysInsideTheWindow() {
        assertThat(departures(schedule(RepeatFrequency.DAILY), "2027-01-05T10:00:00+05:30", 3))
                .containsExactly("2027-01-06T08:30", "2027-01-07T08:30", "2027-01-08T08:30");
    }

    @Test
    void theFirstRideIsNotRepeatedOnItsOwnDay() {
        assertThat(departures(schedule(RepeatFrequency.DAILY), "2027-01-03T10:00:00+05:30", 2))
                .containsExactly("2027-01-05T08:30");
    }

    @Test
    void weekdays_skipTheWeekend() {
        assertThat(departures(schedule(RepeatFrequency.WEEKDAYS), "2027-01-08T09:00:00+05:30", 4))
                .containsExactly("2027-01-11T08:30", "2027-01-12T08:30");
    }

    @Test
    void weekly_usesTheChosenDays_orTheFirstRidesDay() {
        assertThat(departures(schedule(RepeatFrequency.WEEKLY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
                "2027-01-05T09:00:00+05:30", 3))
                .containsExactly("2027-01-06T08:30", "2027-01-08T08:30");
        assertThat(departures(schedule(RepeatFrequency.WEEKLY), "2027-01-09T09:00:00+05:30", 3))
                .containsExactly("2027-01-11T08:30");
    }

    @Test
    void daysAreIndias_notUtcs() {
        // 00:30 on Tuesday in India is still Monday in UTC.
        OffsetDateTime first = OffsetDateTime.parse("2027-01-04T19:00:00Z");
        assertThat(CommuteCalendar.departures(schedule(RepeatFrequency.WEEKLY, DayOfWeek.TUESDAY), first,
                OffsetDateTime.parse("2027-01-10T00:00:00Z"), 3))
                .containsExactly(OffsetDateTime.parse("2027-01-12T00:30:00+05:30"));
    }

    @Test
    void theEndDateIsTheLastDay() {
        RepeatSchedule daily = schedule(RepeatFrequency.DAILY);
        daily.setEndDate(LocalDate.of(2027, 1, 6));
        assertThat(departures(daily, "2027-01-05T07:00:00+05:30", 3))
                .containsExactly("2027-01-05T08:30", "2027-01-06T08:30");
    }

    @Test
    void aScheduleWithoutAFrequencyAsksForNothing() {
        assertThat(departures(schedule(null), "2027-01-05T07:00:00+05:30", 3)).isEmpty();
    }
}
