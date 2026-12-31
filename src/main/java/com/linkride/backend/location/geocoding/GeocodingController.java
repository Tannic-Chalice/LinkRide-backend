package com.linkride.backend.location.geocoding;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.DecimalMax;
import com.linkride.backend.location.GeoPointDto;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Turns a typed address into coordinates, so the app never needs its own Google key.
 * Requires a valid JWT like every other route (see {@link com.linkride.backend.config.SecurityConfig}).
 */
@RestController
@RequestMapping("/api/v1/geocode")
@RequiredArgsConstructor
public class GeocodingController {

    private final GeocodingService geocodingService;

    @GetMapping(params = {"lat", "lng"})
    public ResponseEntity<List<GeoPointDto>> reverseGeocode(
            @RequestParam @DecimalMin("-90") @DecimalMax("90") double lat,
            @RequestParam @DecimalMin("-180") @DecimalMax("180") double lng) {
        return ResponseEntity.ok(geocodingService.reverse(lat, lng));
    }

    /** Best match first; an empty list means nothing was found. */
    @GetMapping(params = "query")
    public ResponseEntity<List<GeoPointDto>> geocode(@RequestParam String query) {
        return ResponseEntity.ok(geocodingService.search(query));
    }
}
