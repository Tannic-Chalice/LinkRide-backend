package com.linkride.backend.transit;

import com.linkride.backend.route.geometry.LatLng;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * How a rider can get to their meeting point, or home from it, by bus or metro. Timetabled journeys come from
 * {@link NimmbusClient}; when it has nothing, {@link TransitPlanner} estimates from our own copy.
 */
@Service
public class TransitService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int SHOWN = 3;
    // Time to spare at the meeting point before the driver gets there.
    private static final Duration SPARE = Duration.ofMinutes(3);
    // How long before the deadline to start looking.
    private static final Duration LOOK_BACK = Duration.ofMinutes(75);
    private static final Duration KEPT = Duration.ofMinutes(5);
    private static final Duration LEFT_ALONE = Duration.ofMinutes(1);
    private static final int REMEMBERED = 200;

    private record Answer(List<Journey> journeys, Instant until) {
    }

    private final NimmbusClient nimmbus;
    private final TransitPlanner planner;
    private final Clock clock;
    private volatile Instant askAgainAt = Instant.MIN;
    private final Map<String, Answer> answers = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Answer> eldest) {
            return size() > REMEMBERED;
        }
    };

    @Autowired
    public TransitService(NimmbusClient nimmbus, TransitPlanner planner) {
        this(nimmbus, planner, Clock.systemUTC());
    }

    TransitService(NimmbusClient nimmbus, TransitPlanner planner, Clock clock) {
        this.nimmbus = nimmbus;
        this.planner = planner;
        this.clock = clock;
    }

    /** At most three. Give {@code arriveBy} to be somewhere in time, or {@code leaveAt} to set out from then. */
    public List<Journey> journeys(LatLng from, LatLng to, OffsetDateTime arriveBy, OffsetDateTime leaveAt) {
        if (!inBengaluru(from) || !inBengaluru(to)) {
            return List.of();
        }
        OffsetDateTime now = clock.instant().atZone(INDIA).toOffsetDateTime();
        OffsetDateTime latest = arriveBy == null ? null : arriveBy.minus(SPARE);
        OffsetDateTime earliest = leaveAt != null && leaveAt.isAfter(now) ? leaveAt : now;
        OffsetDateTime start = arriveBy != null && arriveBy.minus(LOOK_BACK).isAfter(now)
                ? arriveBy.minus(LOOK_BACK) : earliest;

        List<Journey> timetabled = timetabled(from, to, start.atZoneSameInstant(INDIA)).stream()
                .filter(journey -> !journey.leaveAt().isBefore(earliest))
                .filter(journey -> latest == null || !journey.arriveAt().isAfter(latest))
                .sorted(latest == null
                        ? Comparator.comparing(Journey::arriveAt)
                        : Comparator.comparing(Journey::leaveAt).reversed())
                .collect(Collectors.toMap(TransitService::lines, journey -> journey, (first, later) -> first,
                        LinkedHashMap::new))
                .values().stream().limit(SHOWN).toList();
        return timetabled.isEmpty() ? estimated(from, to, latest, earliest) : timetabled;
    }

    private List<Journey> timetabled(LatLng from, LatLng to, ZonedDateTime start) {
        String key = String.format(Locale.ROOT, "%.3f,%.3f,%.3f,%.3f,%d",
                from.lat(), from.lng(), to.lat(), to.lng(), start.toEpochSecond() / 300);
        Instant now = clock.instant();
        synchronized (answers) {
            Answer kept = answers.get(key);
            if (kept != null && now.isBefore(kept.until())) {
                return kept.journeys();
            }
        }
        if (now.isBefore(askAgainAt)) {
            return List.of();
        }
        Optional<List<Journey>> answer = nimmbus.journeys(from, to, start);
        if (answer.isEmpty()) {
            askAgainAt = now.plus(LEFT_ALONE);
            return List.of();
        }
        synchronized (answers) {
            answers.put(key, new Answer(answer.get(), now.plus(KEPT)));
        }
        return answer.get();
    }

    private List<Journey> estimated(LatLng from, LatLng to, OffsetDateTime latest, OffsetDateTime earliest) {
        return planner.ways(from.lat(), from.lng(), to.lat(), to.lng(), latest != null ? latest : earliest).stream()
                .map(way -> {
                    OffsetDateTime leave = latest != null ? latest.minusMinutes(way.totalMinutes()) : earliest;
                    List<TransitPlanner.Leg> legs = way.legs();
                    return new Journey(legs.stream().map(leg -> new Journey.Leg(leg.mode(), leg.line(),
                                    leg == legs.get(0) ? null : leg.from(),
                                    leg == legs.get(legs.size() - 1) ? null : leg.to(), null, leg.minutes())).toList(),
                            leave, leave.plusMinutes(way.totalMinutes()), way.totalMinutes(), true);
                })
                .filter(journey -> !journey.leaveAt().isBefore(earliest))
                .limit(SHOWN)
                .toList();
    }

    private static String lines(Journey journey) {
        return journey.legs().stream().map(Journey.Leg::line).filter(line -> line != null)
                .collect(Collectors.joining("+"));
    }

    private static boolean inBengaluru(LatLng point) {
        return point.lat() > 12.6 && point.lat() < 13.4 && point.lng() > 77.2 && point.lng() < 77.9;
    }
}
