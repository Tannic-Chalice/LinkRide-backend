package com.linkride.backend.discovery.meeting;

import com.linkride.backend.discovery.MatchingProperties;
import com.linkride.backend.route.geometry.LatLng;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RiderTimeTest {

    private final MatchingProperties properties = new MatchingProperties();
    private final LatLng rider = new LatLng(12.90, 77.50);

    // A degree of latitude is about 111.2 km.
    private LatLng north(double meters) {
        return new LatLng(12.90 + meters / 111_195.0, 77.50);
    }

    @Test
    void walksAShortWay() {
        RiderTime.RiderLeg leg = RiderTime.to(rider, north(600), 900, properties);
        assertThat(leg.mode()).isEqualTo(RiderTime.Mode.WALK);
        assertThat(leg.minutes()).isCloseTo(9.75, within(0.1));
        assertThat(leg.meters()).isCloseTo(780, within(3));
    }

    @Test
    void takesAnAutoFurtherOut() {
        RiderTime.RiderLeg leg = RiderTime.to(rider, north(2000), 900, properties);
        assertThat(leg.mode()).isEqualTo(RiderTime.Mode.AUTO);
        assertThat(leg.minutes()).isCloseTo(12.67, within(0.1));
    }

    @Test
    void respectsAShorterWalkLimit() {
        assertThat(RiderTime.to(rider, north(600), 250, properties).mode()).isEqualTo(RiderTime.Mode.AUTO);
    }
}
