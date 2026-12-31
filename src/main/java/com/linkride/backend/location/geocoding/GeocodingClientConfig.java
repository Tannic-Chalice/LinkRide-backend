package com.linkride.backend.location.geocoding;

import com.linkride.backend.route.google.GoogleMapsProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Separate from {@link GeocodingService} so tests can bind a mock server to a plain builder. */
@Configuration
public class GeocodingClientConfig {

    @Bean
    public RestClient googleGeocodingRestClient(RestClient.Builder builder, GoogleMapsProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout((int) properties.getConnectTimeout().toMillis());
        requestFactory.setReadTimeout((int) properties.getReadTimeout().toMillis());

        return builder
                .baseUrl(properties.getGeocodingBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}
