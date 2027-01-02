package com.linkride.backend.transit;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * One way to get from a place to another by bus or metro.
 *
 * @param estimated true when the times are worked out from how often a service runs, not from a timetable
 */
public record Journey(List<Leg> legs, OffsetDateTime leaveAt, OffsetDateTime arriveAt, int minutes,
                      boolean estimated) {

    /**
     * @param mode WALK, AUTO, BUS or METRO
     * @param from null at the start of the journey, which is the caller's own place
     * @param to null at the end of the journey, for the same reason
     * @param departs when the bus or train leaves; null when that is not known
     */
    public record Leg(String mode, String line, String from, String to, OffsetDateTime departs, int minutes) {
    }
}
