package com.linkride.backend.location.geocoding;

import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.route.google.GoogleMapsProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeocodingServiceTest {

    private static final String BASE_URL = "https://maps.googleapis.com/maps/api/geocode/json";

    private MockRestServiceServer server;
    private GeocodingService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        GoogleMapsProperties properties = new GoogleMapsProperties();
        properties.setApiKey("test-api-key");
        service = new GeocodingService(builder.build(), properties);
    }

    private void respond(String json) {
        server.expect(requestTo(startsWith(BASE_URL + "?"))).andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
    }

    @Test
    void search_mapsResultsAndEncodesTheAddress() {
        server.expect(requestTo(startsWith(BASE_URL + "?")))
                .andExpect(queryParam("address", "A%20%26%20B%2C%20Hebbal"))
                .andExpect(queryParam("region", "in"))
                .andExpect(queryParam("key", "test-api-key"))
                .andRespond(withSuccess("""
                        {"status": "OK", "results": [{
                          "formatted_address": "Hebbal, Bengaluru, Karnataka, India",
                          "place_id": "ignored",
                          "geometry": {"location": {"lat": 13.0358, "lng": 77.597}, "location_type": "APPROXIMATE"}
                        }]}""", MediaType.APPLICATION_JSON));

        List<GeoPointDto> places = service.search(" A & B, Hebbal ");

        assertThat(places).singleElement().satisfies(place -> {
            assertThat(place.getName()).isEqualTo("Hebbal");
            assertThat(place.getAddress()).isEqualTo("Hebbal, Bengaluru, Karnataka, India");
            assertThat(place.getLatitude()).isEqualTo(13.0358);
            assertThat(place.getLongitude()).isEqualTo(77.597);
        });
        server.verify();
    }

    @Test
    void reverse_namesThePointButKeepsItExact() {
        server.expect(requestTo(startsWith(BASE_URL + "?")))
                .andExpect(queryParam("latlng", "12.9237%2C77.4987"))
                .andRespond(withSuccess("""
                        {"status": "OK", "results": [
                          {"formatted_address": "RVCE, Mysore Road", "geometry": {"location": {"lat": 12.9, "lng": 77.4}}},
                          {"formatted_address": "Bengaluru", "geometry": {"location": {"lat": 12.8, "lng": 77.3}}}
                        ]}""", MediaType.APPLICATION_JSON));

        assertThat(service.reverse(12.9237, 77.4987)).singleElement().satisfies(place -> {
            assertThat(place.getName()).isEqualTo("RVCE");
            assertThat(place.getLatitude()).isEqualTo(12.9237);
            assertThat(place.getLongitude()).isEqualTo(77.4987);
        });
    }

    @Test
    void search_nothingFound_returnsEmptyList() {
        respond("{\"status\": \"ZERO_RESULTS\", \"results\": []}");

        assertThat(service.search("nowhere")).isEmpty();
    }

    @Test
    void search_deniedByGoogle_isBadGateway() {
        respond("{\"status\": \"REQUEST_DENIED\", \"results\": []}");

        assertThatThrownBy(() -> service.search("Hebbal"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(502));
    }

    @Test
    void search_googleDown_isBadGateway() {
        server.expect(requestTo(startsWith(BASE_URL))).andRespond(withServerError());

        assertThatThrownBy(() -> service.search("Hebbal"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(502));
    }

    @Test
    void search_blankQuery_isRejectedWithoutCallingGoogle() {
        assertThatThrownBy(() -> service.search("  ")).isInstanceOf(IllegalArgumentException.class);
        server.verify();
    }
}
