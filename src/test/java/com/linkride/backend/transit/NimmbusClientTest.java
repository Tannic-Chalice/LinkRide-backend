package com.linkride.backend.transit;

import com.linkride.backend.route.geometry.LatLng;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class NimmbusClientTest {

    private static final LatLng MAJESTIC = new LatLng(12.9767, 77.5713);
    private static final LatLng CAMPUS = new LatLng(12.9237, 77.4987);
    private static final ZonedDateTime MONDAY = ZonedDateTime.parse("2027-01-04T07:30:00+05:30[Asia/Kolkata]");

    private final RestClient.Builder builder = RestClient.builder().baseUrl("http://bus.test");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final NimmbusClient client = new NimmbusClient(builder.build());

    @Test
    void readsTimesAsClockTimesOnTheDayAsked() {
        server.expect(requestTo(containsString("day=Monday")))
                .andRespond(withSuccess(new ClassPathResource("transit/nimmbus-plan.json"), MediaType.APPLICATION_JSON));

        var journeys = client.journeys(MAJESTIC, CAMPUS, MONDAY).orElseThrow();

        assertThat(journeys).hasSize(2);
        Journey bus = journeys.get(1);
        assertThat(bus.leaveAt()).isEqualTo(OffsetDateTime.parse("2027-01-04T07:30:00+05:30"));
        assertThat(bus.arriveAt()).isEqualTo(OffsetDateTime.parse("2027-01-04T08:16:00+05:30"));
        assertThat(bus.minutes()).isEqualTo(46);
        assertThat(bus.estimated()).isFalse();
        assertThat(bus.legs()).extracting(Journey.Leg::mode).containsExactly("WALK", "BUS", "WALK");
        assertThat(bus.legs().get(1).line()).isEqualTo("226-N");
        assertThat(bus.legs().get(1).departs()).isEqualTo(OffsetDateTime.parse("2027-01-04T07:40:00+05:30"));
        // The two ends are the caller's own places, so they have no name here.
        assertThat(bus.legs().get(0).from()).isNull();
        assertThat(bus.legs().get(2).to()).isNull();
    }

    @Test
    void saysItCouldNotAnswerWhenRefused() {
        server.expect(requestTo(containsString("tripplanner"))).andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThat(client.journeys(MAJESTIC, CAMPUS, MONDAY)).isEmpty();
    }

    @Test
    void saysItCouldNotAnswerWhenTheReplyChangesShape() {
        server.expect(requestTo(containsString("tripplanner")))
                .andRespond(withSuccess("{\"surprise\":1}", MediaType.APPLICATION_JSON));

        assertThat(client.journeys(MAJESTIC, CAMPUS, MONDAY)).isEmpty();
    }
}
