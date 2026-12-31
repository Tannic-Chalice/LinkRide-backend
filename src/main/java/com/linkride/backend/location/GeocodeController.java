package com.linkride.backend.location;

import com.fasterxml.jackson.databind.JsonNode;
import com.linkride.backend.route.google.GoogleMapsProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/** Address search for the app, so the Google key stays on the server. */
@Slf4j
@RestController
public class GeocodeController {

    private final GoogleMapsProperties maps;
    private final RestTemplate restTemplate = new RestTemplate();

    public GeocodeController(GoogleMapsProperties maps) {
        this.maps = maps;
    }

    @GetMapping("/api/v1/geocode")
    public List<GeoPointDto> find(@RequestParam(required = false) String query,
                                  @RequestParam(required = false) Double lat,
                                  @RequestParam(required = false) Double lng) {
        UriComponentsBuilder url = UriComponentsBuilder.fromUriString(maps.getGeocodeBaseUrl())
                .queryParam("key", "{key}").queryParam("region", "in");
        URI uri;
        if (query != null && !query.isBlank()) {
            uri = url.queryParam("address", "{address}").encode().build(maps.getApiKey(), query);
        } else if (lat != null && lng != null) {
            uri = url.queryParam("latlng", "{latlng}").encode().build(maps.getApiKey(), lat + "," + lng);
        } else {
            throw new IllegalArgumentException("Give an address, or a latitude and longitude");
        }

        JsonNode reply;
        try {
            reply = restTemplate.getForObject(uri, JsonNode.class);
        } catch (RestClientException e) {
            // The message would carry the request address, and with it the key.
            log.warn("Address search failed: {}", e.getClass().getSimpleName());
            throw unavailable();
        }
        String status = reply == null ? "" : reply.path("status").asText();
        if (!"OK".equals(status) && !"ZERO_RESULTS".equals(status)) {
            log.warn("Address search refused: {} {}", status, reply == null ? "" : reply.path("error_message").asText());
            throw unavailable();
        }

        List<GeoPointDto> places = new ArrayList<>();
        for (JsonNode result : reply.path("results")) {
            if (places.size() == 5) {
                break;
            }
            String address = result.path("formatted_address").asText();
            GeoPointDto place = new GeoPointDto();
            place.setName(address.split(",")[0]);
            place.setAddress(address);
            place.setLatitude(result.path("geometry").path("location").path("lat").asDouble());
            place.setLongitude(result.path("geometry").path("location").path("lng").asDouble());
            places.add(place);
        }
        return places;
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Address search is not available right now");
    }
}
