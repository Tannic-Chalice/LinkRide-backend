package com.linkride.backend.location;

import com.fasterxml.jackson.databind.JsonNode;
import com.linkride.backend.route.google.GoogleMapsProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Address search for the app. OpenStreetMap (through Photon, which allows search-as-you-type) answers
 * first; Google is asked only when it finds nothing, and its key stays on the server.
 */
@Slf4j
@RestController
public class GeocodeController {

    // Minimum longitude and latitude, then maximum: India.
    private static final String BOUNDS = "68,6,98,36";

    private final GoogleMapsProperties maps;
    private final String photonUrl;
    private final double nearLat;
    private final double nearLng;
    private final RestTemplate restTemplate;

    public GeocodeController(GoogleMapsProperties maps,
                             @Value("${linkride.geocode.photon-url:https://photon.komoot.io}") String photonUrl,
                             @Value("${linkride.geocode.near-lat:12.9716}") double nearLat,
                             @Value("${linkride.geocode.near-lng:77.5946}") double nearLng) {
        this.maps = maps;
        this.photonUrl = photonUrl;
        this.nearLat = nearLat;
        this.nearLng = nearLng;
        SimpleClientHttpRequestFactory timeouts = new SimpleClientHttpRequestFactory();
        timeouts.setConnectTimeout(3000);
        timeouts.setReadTimeout(3000);
        this.restTemplate = new RestTemplate(timeouts);
    }

    @GetMapping("/api/v1/geocode")
    public List<GeoPointDto> find(@RequestParam(required = false) String query,
                                  @RequestParam(required = false) Double lat,
                                  @RequestParam(required = false) Double lng) {
        boolean byName = query != null && !query.isBlank();
        if (!byName && (lat == null || lng == null)) {
            throw new IllegalArgumentException("Give an address, or a latitude and longitude");
        }

        List<GeoPointDto> found = null;
        try {
            found = openStreetMap(byName ? query : null, lat, lng);
            if (!found.isEmpty()) {
                return found;
            }
        } catch (RestClientException e) {
            log.warn("OpenStreetMap search failed: {}", e.getClass().getSimpleName());
        }
        try {
            return google(byName ? query : null, lat, lng);
        } catch (ResponseStatusException e) {
            // Nothing found is still an answer.
            if (found != null) {
                return found;
            }
            throw e;
        }
    }

    private List<GeoPointDto> openStreetMap(String query, Double lat, Double lng) {
        UriComponentsBuilder url = UriComponentsBuilder.fromUriString(photonUrl).queryParam("lang", "en");
        URI uri = query != null
                ? url.path("/api").queryParam("q", "{q}").queryParam("limit", 5).queryParam("bbox", BOUNDS)
                        .queryParam("lat", nearLat).queryParam("lon", nearLng).encode().build(query)
                : url.path("/reverse").queryParam("lat", lat).queryParam("lon", lng).queryParam("limit", 1)
                        .encode().build().toUri();

        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.USER_AGENT, "campus-rides-address-search");
        JsonNode reply = restTemplate.exchange(uri, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class)
                .getBody();

        List<GeoPointDto> places = new ArrayList<>();
        if (reply == null) {
            return places;
        }
        for (JsonNode feature : reply.path("features")) {
            JsonNode at = feature.path("geometry").path("coordinates");
            JsonNode properties = feature.path("properties");
            String street = (properties.path("housenumber").asText("") + " "
                    + properties.path("street").asText("")).trim();
            var parts = new LinkedHashSet<String>();
            for (String part : new String[] {properties.path("name").asText(""), street,
                    properties.path("locality").asText(""), properties.path("district").asText(""),
                    properties.path("city").asText(""), properties.path("state").asText("")}) {
                if (!part.isBlank()) {
                    parts.add(part);
                }
            }
            if (parts.isEmpty() || at.size() < 2) {
                continue;
            }
            // GeoJSON puts the longitude first.
            places.add(place(String.join(", ", parts), at.get(1).asDouble(), at.get(0).asDouble()));
        }
        return places;
    }

    private List<GeoPointDto> google(String query, Double lat, Double lng) {
        UriComponentsBuilder url = UriComponentsBuilder.fromUriString(maps.getGeocodeBaseUrl())
                .queryParam("key", "{key}").queryParam("region", "in");
        URI uri;
        if (query != null) {
            uri = url.queryParam("address", "{address}").encode().build(maps.getApiKey(), query);
        } else {
            uri = url.queryParam("latlng", "{latlng}").encode().build(maps.getApiKey(), lat + "," + lng);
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
            places.add(place(result.path("formatted_address").asText(),
                    result.path("geometry").path("location").path("lat").asDouble(),
                    result.path("geometry").path("location").path("lng").asDouble()));
        }
        return places;
    }

    private static GeoPointDto place(String address, double latitude, double longitude) {
        GeoPointDto place = new GeoPointDto();
        place.setName(address.split(",")[0]);
        place.setAddress(address);
        place.setLatitude(latitude);
        place.setLongitude(longitude);
        return place;
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Address search is not available right now");
    }
}
