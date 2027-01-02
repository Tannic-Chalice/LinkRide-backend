package com.linkride.backend.transit;

import com.linkride.backend.transit.TransitData.Line;
import com.linkride.backend.transit.TransitData.Network;
import com.linkride.backend.transit.TransitData.Stop;
import com.linkride.backend.transit.TransitPlanner.Leg;
import com.linkride.backend.transit.TransitPlanner.Way;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TransitPlannerTest {

    // A Wednesday morning in Bengaluru.
    private static final OffsetDateTime NINE = OffsetDateTime.parse("2027-01-06T09:00:00+05:30");

    // Stops a few kilometres apart, going north then east.
    private static final Stop WEST = new Stop("w", "West", 12.90, 77.50);
    private static final Stop MIDDLE = new Stop("m", "Middle", 12.95, 77.50);
    private static final Stop EAST = new Stop("e", "East", 12.95, 77.56);

    private static Map<String, Integer[]> every(int minutes) {
        Integer[] hours = new Integer[24];
        Arrays.fill(hours, minutes);
        return Map.of("weekday", hours, "saturday", hours, "sunday", new Integer[24]);
    }

    private static final Network METRO = new Network(List.of(WEST, MIDDLE, EAST), List.of(
            new Line("Green", List.of("w", "m"), List.of(0, 10), every(8)),
            new Line("Purple", List.of("m", "e"), List.of(0, 12), every(10))));

    private static final Network BUS = new Network(List.of(WEST, EAST),
            List.of(new Line("401", List.of("w", "e"), List.of(0, 30), every(20))));

    private static final Network NONE = new Network(List.of(), List.of());

    private static List<Way> ways(Network metro, Network bus, Stop from, Stop to, OffsetDateTime by) {
        return new TransitPlanner(new TransitData(metro, bus))
                .ways(from.lat(), from.lng(), to.lat(), to.lng(), by);
    }

    @Test
    void changesMetroLinesAndCountsTheWaits() {
        Way way = ways(METRO, NONE, WEST, EAST, NINE).get(0);
        assertThat(way.legs()).extracting(Leg::line).containsExactly("Green", "Purple");
        // 4 waiting + 10, then 5 changing + 5 waiting + 12.
        assertThat(way.totalMinutes()).isEqualTo(36);
    }

    @Test
    void findsADirectBusAndWalksToIt() {
        Stop nearWest = new Stop("x", "Home", 12.8995, 77.50);
        Way way = ways(NONE, BUS, nearWest, EAST, NINE).get(0);
        assertThat(way.legs()).extracting(Leg::mode).containsExactly("WALK", "BUS");
        assertThat(way.legs().get(1).minutes()).isEqualTo(40);
    }

    @Test
    void neverRidesALineBackwards() {
        assertThat(ways(METRO, BUS, EAST, WEST, NINE)).isEmpty();
    }

    @Test
    void offersNothingWhenNothingRuns() {
        OffsetDateTime sunday = OffsetDateTime.parse("2027-01-10T09:00:00+05:30");
        assertThat(ways(METRO, BUS, WEST, EAST, sunday)).isEmpty();
    }

    @Test
    void stillAnswersWithoutTheFiles() {
        assertThat(TransitData.load("transit/missing.json.gz").lines()).isEmpty();
    }

    @Test
    void readsTheFilesItShipsWith() {
        assertThat(TransitData.load("transit/metro.json.gz").lines()).isNotEmpty();
        assertThat(TransitData.load("transit/bus.json.gz").lines()).isNotEmpty();
    }
}
