package com.linkride.backend.transit;

import com.linkride.backend.route.geometry.LatLng;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TransitServiceTest {

    private static final LatLng HOME = new LatLng(12.9767, 77.5713);
    private static final LatLng MEET = new LatLng(12.9237, 77.4987);

    private final NimmbusClient nimmbus = mock(NimmbusClient.class);
    private final TransitPlanner planner = mock(TransitPlanner.class);
    // Seven in the morning.
    private final TransitService service =
            new TransitService(nimmbus, planner, Clock.fixed(at("07:00").toInstant(), ZoneOffset.UTC));

    private static OffsetDateTime at(String time) {
        return OffsetDateTime.parse("2027-01-04T" + time + ":00+05:30");
    }

    private static Journey bus(String line, String leave, String arrive) {
        return new Journey(List.of(new Journey.Leg("BUS", line, null, null, at(leave), 20)),
                at(leave), at(arrive), 20, false);
    }

    private void nimmbusSays(Journey... journeys) {
        when(nimmbus.journeys(any(), any(), any())).thenReturn(Optional.of(List.of(journeys)));
    }

    @Test
    void toBeThereByATimeOffersTheLatestThatStillMakeIt() {
        nimmbusSays(bus("1", "06:50", "07:20"), bus("2", "07:10", "07:40"), bus("3", "07:20", "07:50"),
                bus("3", "07:05", "07:35"), bus("4", "07:40", "08:10"));

        var ways = service.journeys(HOME, MEET, at("08:00"), null);

        // Gone already, and too late for 8:00 with a few minutes spare, are both left out. One per line.
        assertThat(ways).extracting(way -> way.legs().get(0).line()).containsExactly("3", "2");
        assertThat(ways.get(0).leaveAt()).isEqualTo(at("07:20"));
    }

    @Test
    void afterATimeOffersTheOnesThatArriveFirst() {
        nimmbusSays(bus("1", "07:50", "08:40"), bus("2", "08:05", "08:30"), bus("3", "07:10", "07:40"));

        var ways = service.journeys(HOME, MEET, null, at("07:45"));

        assertThat(ways).extracting(way -> way.legs().get(0).line()).containsExactly("2", "1");
    }

    @Test
    void estimatesFromOurOwnTimetablesWhenTheyCannotAnswer() {
        when(nimmbus.journeys(any(), any(), any())).thenReturn(Optional.empty());
        when(planner.ways(anyDouble(), anyDouble(), anyDouble(), anyDouble(), any())).thenReturn(List.of(
                new TransitPlanner.Way(List.of(
                        new TransitPlanner.Leg("WALK", "your place", "Stop A", 5, null),
                        new TransitPlanner.Leg("BUS", "Stop A", "meeting point", 22, "500D")), 27)));

        var ways = service.journeys(HOME, MEET, at("08:30"), null);

        assertThat(ways).singleElement().satisfies(way -> {
            assertThat(way.estimated()).isTrue();
            assertThat(way.leaveAt()).isEqualTo(at("08:00"));
            assertThat(way.arriveAt()).isEqualTo(at("08:27"));
            assertThat(way.legs().get(0).from()).isNull();
            assertThat(way.legs().get(1).to()).isNull();
            assertThat(way.legs().get(1).departs()).isNull();
        });
    }

    @Test
    void leavesThemAloneForAMinuteAfterAFailure() {
        when(nimmbus.journeys(any(), any(), any())).thenReturn(Optional.empty());

        service.journeys(HOME, MEET, at("08:00"), null);
        service.journeys(HOME, MEET, at("09:00"), null);

        verify(nimmbus, times(1)).journeys(any(), any(), any());
    }

    @Test
    void asksOnceForTheSameTrip() {
        nimmbusSays(bus("1", "07:20", "07:50"));

        service.journeys(HOME, MEET, at("08:00"), null);
        var again = service.journeys(HOME, MEET, at("08:00"), null);

        assertThat(again).hasSize(1);
        verify(nimmbus, times(1)).journeys(any(), any(), any());
    }

    @Test
    void knowsNothingOutsideBengaluru() {
        assertThat(service.journeys(new LatLng(19.07, 72.87), MEET, at("08:00"), null)).isEmpty();
        verifyNoInteractions(nimmbus, planner);
    }
}
