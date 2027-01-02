package com.linkride.backend.transit;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Bengaluru's metro and bus timetables, made by tools/transit/build.py from Vonter's bmrcl-gtfs and
 * bmtc-gtfs (ODbL). The app must credit them wherever these times are shown.
 */
@Slf4j
@Component
public class TransitData {

    public record Stop(String id, String name, double lat, double lng) {
    }

    /** One route in one direction. Headway is minutes between departures for each hour, null when none leave. */
    public record Line(String name, List<String> stopIds, List<Integer> minutes, Map<String, Integer[]> headway) {
    }

    public record Network(List<Stop> stops, List<Line> lines) {
    }

    private final Network metro;
    // Large, and only needed when the timetabled source cannot answer, so read on first use.
    private Network bus;

    @Autowired
    public TransitData() {
        this(load("transit/metro.json.gz"), null);
    }

    TransitData(Network metro, Network bus) {
        this.metro = metro;
        this.bus = bus;
    }

    Network metro() {
        return metro;
    }

    synchronized Network bus() {
        if (bus == null) {
            bus = load("transit/bus.json.gz");
        }
        return bus;
    }

    // Search must keep working without these, so a bad file only means no transit.
    static Network load(String path) {
        try (InputStream in = new GZIPInputStream(new ClassPathResource(path).getInputStream())) {
            return new ObjectMapper().readValue(in, Network.class);
        } catch (IOException e) {
            log.warn("Transit file {} could not be read: {}", path, e.getMessage());
            return new Network(List.of(), List.of());
        }
    }
}
