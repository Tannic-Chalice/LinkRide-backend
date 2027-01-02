package com.linkride.backend.transit;

import com.fasterxml.jackson.databind.JsonNode;
import com.linkride.backend.route.geometry.LatLng;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Bus and metro journeys from the servers behind the Namma BMTC app, as described at nimmbus.pages.dev.
 * That is unofficial: BMTC and Chalo have not agreed to it and may block or change it at any time, so every
 * failure here is an empty answer and the caller has its own fallback. No account, OTP or key is used.
 */
@Slf4j
@Component
public class NimmbusClient {

    // The details the documented request carries. They say nothing about the rider.
    private static final String META = "{\"city\":\"bengaluru\",\"osVersion\":35,\"language\":\"en\","
            + "\"androidModel\":\"generic-client\",\"androidVersionCode\":1340}";

    private final RestClient http;

    @Autowired
    public NimmbusClient(@Value("${linkride.transit.nimmbus-url:https://production.zophop.com}") String url,
                         @Value("${linkride.transit.timeout-millis:4000}") int timeoutMillis) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(timeoutMillis));
        factory.setReadTimeout(Duration.ofMillis(timeoutMillis));
        this.http = RestClient.builder().baseUrl(url).requestFactory(factory)
                .defaultHeader("User-Agent", "transit-client").build();
    }

    NimmbusClient(RestClient http) {
        this.http = http;
    }

    /** Direct journeys setting out from {@code start} or later. Empty when they could not answer. */
    public Optional<List<Journey>> journeys(LatLng from, LatLng to, ZonedDateTime start) {
        try {
            long epoch = start.toEpochSecond();
            JsonNode reply = http.get()
                    .uri("/scheduler_v4/v5/bengaluru/tripplanner?from_lat={fromLat}&from_lon={fromLon}"
                                    + "&to_lat={toLat}&to_lon={toLon}&mode=transit&start_time={start}&day={day}"
                                    + "&startTimeMillis={millis}&itinerary_type=direct&meta={meta}",
                            from.lat(), from.lng(), to.lat(), to.lng(), epoch,
                            start.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH), epoch * 1000, META)
                    .retrieve().body(JsonNode.class);
            JsonNode itineraries = reply == null ? null : reply.path("payload").get("itineraries");
            if (itineraries == null || !itineraries.isArray()) {
                log.warn("Bus journeys: the reply was not in the shape expected");
                return Optional.empty();
            }
            List<Journey> journeys = new ArrayList<>();
            itineraries.forEach(itinerary -> read(itinerary.path("legs"), start).ifPresent(journeys::add));
            return Optional.of(journeys);
        } catch (Exception e) {
            // The message can hold the request address, which has the rider's position in it.
            log.warn("Bus journeys: no answer ({})", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    // Times come as seconds since midnight, and go past a day for services running after it.
    private static Optional<Journey> read(JsonNode legs, ZonedDateTime start) {
        LocalDate day = start.toLocalDate();
        List<Journey.Leg> read = new ArrayList<>();
        OffsetDateTime leaveAt = null;
        OffsetDateTime arriveAt = null;
        for (int i = 0; i < legs.size(); i++) {
            JsonNode leg = legs.get(i);
            if (!leg.hasNonNull("start_time") || !leg.hasNonNull("end_time")) {
                return Optional.empty();
            }
            String mode = leg.path("mode").asText();
            boolean riding = "BUS".equals(mode) || "METRO".equals(mode);
            OffsetDateTime begins = clock(day, start, leg.get("start_time").asLong());
            leaveAt = leaveAt == null ? begins : leaveAt;
            arriveAt = clock(day, start, leg.get("end_time").asLong());
            read.add(new Journey.Leg(mode,
                    riding ? leg.path("route_name").asText(null) : null,
                    i == 0 ? null : leg.path("start_place_name").asText(null),
                    i == legs.size() - 1 ? null : leg.path("end_place_name").asText(null),
                    riding ? begins : null,
                    (int) Math.ceil(leg.path("travel_time").asLong() / 60.0)));
        }
        if (read.stream().noneMatch(leg -> leg.departs() != null)) {
            return Optional.empty();
        }
        return Optional.of(new Journey(read, leaveAt, arriveAt,
                (int) Math.ceil(Duration.between(leaveAt, arriveAt).toSeconds() / 60.0), false));
    }

    private static OffsetDateTime clock(LocalDate day, ZonedDateTime start, long seconds) {
        return day.atStartOfDay(start.getZone()).plusSeconds(seconds).toOffsetDateTime();
    }
}
