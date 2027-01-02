package com.linkride.backend.route.osrm;

import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.route.RouteFailureReason;
import com.linkride.backend.route.RouteProvider;
import com.linkride.backend.route.RouteResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Real road routes from an OSRM server (OpenStreetMap data, no key). The default address is the
 * project's public demo server, which is for light testing only, about one request a second.
 * Point {@code linkride.osrm.base-url} at our own server before real use. No live traffic.
 */
@Slf4j
@Service
@ConditionalOnProperty(prefix = "linkride.routing", name = "provider", havingValue = "osrm")
public class OsrmRouteProvider implements RouteProvider {

    private final RestClient client;

    @Autowired
    public OsrmRouteProvider(RestClient.Builder builder,
                             @Value("${linkride.osrm.base-url:https://router.project-osrm.org}") String baseUrl) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(3000);
        requestFactory.setReadTimeout(5000);
        this.client = builder.baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.USER_AGENT, "linkride")
                .requestFactory(requestFactory)
                .build();
    }

    OsrmRouteProvider(RestClient client) {
        this.client = client;
    }

    private record Response(String code, List<Route> routes) {
    }

    private record Route(String geometry, double distance, double duration) {
    }

    @Override
    public RouteResult computeRoute(GeoPointDto pickup, List<GeoPointDto> waypoints, GeoPointDto destination) {
        List<GeoPointDto> points = new ArrayList<>();
        points.add(pickup);
        if (waypoints != null) {
            points.addAll(waypoints);
        }
        points.add(destination);
        String path = points.stream()
                .map(point -> point.getLongitude() + "," + point.getLatitude())
                .collect(Collectors.joining(";"));

        try {
            Response response = client.get()
                    .uri("/route/v1/driving/" + path + "?overview=full&geometries=polyline")
                    .retrieve()
                    .body(Response.class);
            if (response == null || !"Ok".equals(response.code()) || response.routes().isEmpty()) {
                return RouteResult.pending(RouteFailureReason.UNKNOWN_ERROR);
            }
            Route route = response.routes().get(0);
            return RouteResult.ready(route.geometry(),
                    (int) Math.round(route.distance()), (int) Math.round(route.duration()));
        } catch (HttpClientErrorException.TooManyRequests e) {
            return RouteResult.pending(RouteFailureReason.OVER_QUERY_LIMIT);
        } catch (HttpClientErrorException.BadRequest e) {
            // OSRM answers 400 both for "no road there" and for a malformed request.
            log.warn("OSRM refused a route: {}", e.getResponseBodyAsString());
            String body = e.getResponseBodyAsString();
            return RouteResult.unroutable(body.contains("NoRoute") || body.contains("NoSegment")
                    ? RouteFailureReason.ZERO_RESULTS
                    : RouteFailureReason.INVALID_REQUEST);
        } catch (RestClientException e) {
            log.warn("OSRM call failed: {}", e.getMessage());
            return RouteResult.pending(e.getCause() instanceof SocketTimeoutException
                    ? RouteFailureReason.TIMEOUT
                    : RouteFailureReason.CONNECTION_FAILURE);
        }
    }
}
