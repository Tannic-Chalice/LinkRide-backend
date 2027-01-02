package com.linkride.backend.transit;

import com.linkride.backend.route.geometry.LatLng;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;

/** A POST so that where a rider is does not end up in server logs. Signed-in users only. */
@RestController
@RequestMapping("/api/v1/transit")
@RequiredArgsConstructor
public class TransitController {

    public record Point(@NotNull Double latitude, @NotNull Double longitude) {
        private LatLng latLng() {
            return new LatLng(latitude, longitude);
        }
    }

    public record Request(@NotNull @Valid Point from, @NotNull @Valid Point to,
                          OffsetDateTime arriveBy, OffsetDateTime leaveAt) {
    }

    public record Response(List<Journey> journeys) {
    }

    private final TransitService service;

    @PostMapping("/journeys")
    public Response journeys(@Valid @RequestBody Request request) {
        if ((request.arriveBy() == null) == (request.leaveAt() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give arriveBy or leaveAt, not both");
        }
        return new Response(service.journeys(request.from().latLng(), request.to().latLng(),
                request.arriveBy(), request.leaveAt()));
    }
}
