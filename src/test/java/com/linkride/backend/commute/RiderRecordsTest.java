package com.linkride.backend.commute;

import com.linkride.backend.booking.BookingResponse;
import com.linkride.backend.booking.BookingRideSummaryDto;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.booking.RiderRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RiderRecordsTest {

    @Mock
    private CommuteRepository commutes;

    private final UUID driverId = UUID.randomUUID();
    private final UUID riderId = UUID.randomUUID();

    private BookingResponse request(BookingStatus status) {
        return BookingResponse.builder()
                .passengerId(riderId)
                .status(status)
                .ride(BookingRideSummaryDto.builder().driverId(driverId).build())
                .build();
    }

    @Test
    void theDriverSeesTheFactsOnAPendingRequest() {
        when(commutes.countsFor(riderId, 3)).thenReturn(new CommuteRepository.Counts() {
            public long getLateCancellations() {
                return 2;
            }

            public long getNoShows() {
                return 1;
            }
        });

        assertThat(new RiderRecords(commutes, 3).forDriver(driverId, request(BookingStatus.PENDING)).getRiderRecord())
                .isEqualTo(new RiderRecord(2, 1, 3));
    }

    @Test
    void nobodyElseSeesThem_andNotOnceTheRequestIsDecided() {
        RiderRecords records = new RiderRecords(commutes, 3);

        assertThat(records.forDriver(riderId, request(BookingStatus.PENDING)).getRiderRecord()).isNull();
        assertThat(records.forDriver(driverId, request(BookingStatus.ACCEPTED)).getRiderRecord()).isNull();
    }
}
