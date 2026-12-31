package com.linkride.backend.location.geocoding;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.route.google.GoogleMapsProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** Address lookup backed by the Google Geocoding API. */
@Slf4j
@Service
public class GeocodingService {

    private static final int MAX_QUERY_LENGTH = 300;
    private static final int MAX_RESULTS = 5;
    private static final int MAX_NAME_LENGTH = 255;

    private final RestClient restClient;
    private final String apiKey;

    public GeocodingService(@Qualifier("googleGeocodingRestClient") RestClient restClient,
                            GoogleMapsProperties properties) {
        this.restClient = restClient;
        this.apiKey = properties.getApiKey();
    }

    public List<GeoPointDto> search(String query) {
        String address = query.trim();
        if (address.isEmpty() || address.length() > MAX_QUERY_LENGTH) {
            throw new IllegalArgumentException("Enter an address of up to " + MAX_QUERY_LENGTH + " characters");
        }

        // Passed as URI variables so characters such as & and + in an address stay encoded.
        return call("?address={address}&region=in&key={key}", address, apiKey);
    }

    /** The address at a point, such as where the phone is now. */
    public List<GeoPointDto> reverse(double latitude, double longitude) {
        return call("?latlng={latlng}&key={key}", latitude + "," + longitude, apiKey).stream()
                .limit(1)
                .peek(place -> {
                    // Keep the exact point: the address Google finds can be some way off.
                    place.setLatitude(latitude);
                    place.setLongitude(longitude);
                })
                .toList();
    }

    private List<GeoPointDto> call(String uri, Object... variables) {
        Response response;
        try {
            response = restClient.get()
                    .uri(uri, variables)
                    .retrieve()
                    .body(Response.class);
        } catch (RestClientException e) {
            log.warn("Google Geocoding call failed: {}", e.getClass().getSimpleName());
            throw unavailable();
        }

        String status = response == null ? null : response.status();
        if ("ZERO_RESULTS".equals(status)) {
            return List.of();
        }
        if (!"OK".equals(status) || response.results() == null) {
            log.warn("Google Geocoding returned status {}", status);
            throw unavailable();
        }
        return response.results().stream().limit(MAX_RESULTS).map(this::toDto).toList();
    }

    private GeoPointDto toDto(Result result) {
        String name = result.formattedAddress().split(",")[0].trim();
        GeoPointDto dto = new GeoPointDto();
        dto.setName(name.substring(0, Math.min(name.length(), MAX_NAME_LENGTH)));
        dto.setAddress(result.formattedAddress());
        dto.setLatitude(result.geometry().location().lat());
        dto.setLongitude(result.geometry().location().lng());
        return dto;
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Address lookup is not available right now");
    }

    private record Response(String status, List<Result> results) {
    }

    private record Result(@JsonProperty("formatted_address") String formattedAddress, Geometry geometry) {
    }

    private record Geometry(Location location) {
    }

    private record Location(double lat, double lng) {
    }
}
