package com.linkride.backend.commute;

import com.linkride.backend.booking.BookingResponse;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.booking.RiderRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Adds a rider's late cancellations and no-shows to what their driver sees while deciding. */
@Component
public class RiderRecords {

    private final CommuteRepository commutes;
    private final int lateHours;

    public RiderRecords(CommuteRepository commutes,
                        @Value("${linkride.commute.late-cancel-hours:3}") int lateHours) {
        this.commutes = commutes;
        this.lateHours = lateHours;
    }

    public BookingResponse forDriver(UUID viewerId, BookingResponse booking) {
        if (booking.getStatus() == BookingStatus.PENDING && viewerId.equals(booking.getRide().getDriverId())) {
            CommuteRepository.Counts counts = commutes.countsFor(booking.getPassengerId(), lateHours);
            booking.setRiderRecord(
                    new RiderRecord(counts.getLateCancellations(), counts.getNoShows(), lateHours));
        }
        return booking;
    }
}
