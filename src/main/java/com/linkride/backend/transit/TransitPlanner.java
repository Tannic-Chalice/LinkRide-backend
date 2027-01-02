package com.linkride.backend.transit;

import com.linkride.backend.transit.TransitData.Line;
import com.linkride.backend.transit.TransitData.Network;
import com.linkride.backend.transit.TransitData.Stop;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;

/**
 * How to get from one point to another by metro (with changes) or by one direct bus, arriving by a given
 * time. Times are estimates: waits are half the gap between departures.
 */
@Component
public class TransitPlanner {

    public record Leg(String mode, String from, String to, int minutes, String line) {
    }

    public record Way(List<Leg> legs, int totalMinutes) {
    }

    private record Near(Stop stop, double meters) {
    }

    /** Where a metro search has got to: a station, and the line it was reached on. */
    private record Step(String stopId, Line line, int minutes, Step previous) {
    }

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int CHANGE_MINUTES = 5;
    private static final int STATIONS_TRIED = 3;
    private static final double BUS_STOP_METERS = 600;
    private static final double WALK_METERS = 900;

    private final TransitData data;

    public TransitPlanner(TransitData data) {
        this.data = data;
    }

    /** The quickest metro way and the quickest bus way, quickest first. Empty when neither runs. */
    public List<Way> ways(double fromLat, double fromLng, double toLat, double toLng, OffsetDateTime arriveBy) {
        ZonedDateTime by = arriveBy.atZoneSameInstant(INDIA);
        List<Way> ways = new ArrayList<>();
        ways.add(metro(fromLat, fromLng, toLat, toLng, by));
        ways.add(bus(fromLat, fromLng, toLat, toLng, by));
        return ways.stream().filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(Way::totalMinutes)).toList();
    }

    private Way metro(double fromLat, double fromLng, double toLat, double toLng, ZonedDateTime by) {
        Network network = data.metro();
        Map<String, Stop> stops = byId(network);
        List<Near> ends = nearest(network, toLat, toLng).stream().limit(STATIONS_TRIED).toList();
        Way best = null;
        for (Near start : nearest(network, fromLat, fromLng).stream().limit(STATIONS_TRIED).toList()) {
            for (Near end : ends) {
                // Getting to and from the stations must be less of a trip than going there directly.
                if (start.stop().equals(end.stop())
                        || start.meters() + end.meters() >= meters(fromLat, fromLng, toLat, toLng)) {
                    continue;
                }
                Step arrived = shortest(network, start.stop().id(), end.stop().id(), by);
                if (arrived == null) {
                    continue;
                }
                List<Leg> legs = new ArrayList<>();
                // Walk back along the search, joining the hops made on one line into one leg.
                for (Step step = arrived; step.previous() != null; ) {
                    Step first = step;
                    while (first.previous().line() == step.line()) {
                        first = first.previous();
                    }
                    Step boarded = first.previous();
                    legs.add(0, new Leg("METRO", stops.get(boarded.stopId()).name(), stops.get(step.stopId()).name(),
                            step.minutes() - boarded.minutes(), step.line().name()));
                    step = boarded;
                }
                Way way = way(start, legs, end);
                if (best == null || way.totalMinutes() < best.totalMinutes()) {
                    best = way;
                }
            }
        }
        return best;
    }

    private Step shortest(Network network, String from, String to, ZonedDateTime by) {
        PriorityQueue<Step> queue = new PriorityQueue<>(Comparator.comparingInt(Step::minutes));
        Map<String, Integer> settled = new HashMap<>();
        queue.add(new Step(from, null, 0, null));
        while (!queue.isEmpty()) {
            Step step = queue.poll();
            if (step.stopId().equals(to)) {
                return step;
            }
            String state = step.stopId() + "/" + System.identityHashCode(step.line());
            if (settled.putIfAbsent(state, step.minutes()) != null) {
                continue;
            }
            for (Line line : network.lines()) {
                int at = line.stopIds().indexOf(step.stopId());
                if (at < 0 || at == line.stopIds().size() - 1) {
                    continue;
                }
                int cost = line.minutes().get(at + 1) - line.minutes().get(at);
                if (line != step.line()) {
                    Integer headway = headway(line, by);
                    if (headway == null) {
                        continue;
                    }
                    cost += (headway + 1) / 2 + (step.line() == null ? 0 : CHANGE_MINUTES);
                }
                queue.add(new Step(line.stopIds().get(at + 1), line, step.minutes() + cost, step));
            }
        }
        return null;
    }

    private Way bus(double fromLat, double fromLng, double toLat, double toLng, ZonedDateTime by) {
        Network network = data.bus();
        List<Near> starts = within(network, fromLat, fromLng);
        List<Near> ends = within(network, toLat, toLng);
        Way best = null;
        for (Line line : network.lines()) {
            for (Near start : starts) {
                int on = line.stopIds().indexOf(start.stop().id());
                if (on < 0) {
                    continue;
                }
                for (Near end : ends) {
                    int off = line.stopIds().lastIndexOf(end.stop().id());
                    if (off <= on) {
                        continue;
                    }
                    int ride = line.minutes().get(off) - line.minutes().get(on);
                    // The headway is for the hour the bus set out, not the hour it is boarded.
                    Integer headway = headway(line, by.minusMinutes(ride + line.minutes().get(on)));
                    if (headway == null) {
                        continue;
                    }
                    Way way = way(start, List.of(new Leg("BUS", start.stop().name(), end.stop().name(),
                            ride + (headway + 1) / 2, line.name())), end);
                    if (best == null || way.totalMinutes() < best.totalMinutes()) {
                        best = way;
                    }
                }
            }
        }
        return best;
    }

    // Adds the walk or auto at each end.
    private static Way way(Near start, List<Leg> ride, Near end) {
        List<Leg> legs = new ArrayList<>();
        if (start.meters() > 0) {
            legs.add(access("your place", start.stop().name(), start.meters()));
        }
        legs.addAll(ride);
        if (end.meters() > 0) {
            legs.add(access(end.stop().name(), "meeting point", end.meters()));
        }
        return new Way(legs, legs.stream().mapToInt(Leg::minutes).sum());
    }

    // Streets are about 1.3 times the straight line. Walking is 80 m a minute; an auto waits 4 and does 18 km/h.
    private static Leg access(String from, String to, double meters) {
        double road = meters * 1.3;
        return meters <= WALK_METERS
                ? new Leg("WALK", from, to, (int) Math.ceil(road / 80), null)
                : new Leg("AUTO", from, to, (int) Math.ceil(4 + road / 300), null);
    }

    private static Integer headway(Line line, ZonedDateTime at) {
        String day = at.getDayOfWeek() == DayOfWeek.SUNDAY ? "sunday"
                : at.getDayOfWeek() == DayOfWeek.SATURDAY ? "saturday" : "weekday";
        return line.headway().get(day)[at.getHour()];
    }

    private static Map<String, Stop> byId(Network network) {
        Map<String, Stop> stops = new HashMap<>();
        network.stops().forEach(stop -> stops.put(stop.id(), stop));
        return stops;
    }

    private static List<Near> nearest(Network network, double lat, double lng) {
        return network.stops().stream()
                .map(stop -> new Near(stop, meters(lat, lng, stop.lat(), stop.lng())))
                .sorted(Comparator.comparingDouble(Near::meters))
                .toList();
    }

    private static List<Near> within(Network network, double lat, double lng) {
        return nearest(network, lat, lng).stream().filter(near -> near.meters() <= BUS_STOP_METERS).toList();
    }

    // Flat-earth distance, which is accurate enough across one city.
    private static double meters(double lat, double lng, double toLat, double toLng) {
        double north = (toLat - lat) * 111_320;
        double east = (toLng - lng) * 111_320 * Math.cos(Math.toRadians(lat));
        return Math.hypot(north, east);
    }
}
