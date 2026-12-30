package com.linkride.backend.booking;

/** Plain facts about a rider, shown to a driver deciding on their request. Not a score. */
public record RiderRecord(long lateCancellations, long noShows, int lateWithinHours) {
}
