package com.linkride.backend.e2e;

import com.linkride.backend.account.RestrictionHolds;
import com.linkride.backend.account.SupabaseAccounts;
import com.fasterxml.jackson.databind.JsonNode;
import com.linkride.backend.boarding.OtpNotificationService;
import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeRepository;
import com.linkride.backend.commute.CommuteGenerator;
import com.linkride.backend.config.JwtService;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.repository.VehicleRepository;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.route.geometry.GeoMath;
import com.linkride.backend.route.geometry.RoutePoint;
import com.linkride.backend.safety.CollegeAdmin;
import com.linkride.backend.safety.CollegeAdminRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.lang.reflect.Type;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * One whole ride over real HTTP and WebSocket against a throwaway PostGIS database with the real
 * Flyway migrations. Only the outside world is replaced: login tokens, routing, push and OTP
 * delivery. Skips itself when Docker is not available.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "linkride.routing.provider=synthetic",
        "linkride.notifications.push-provider=logging",
        "linkride.devtools.enabled=false",
        "SUPABASE_DB_PASSWORD=unused",
        "SUPABASE_JWT_SECRET=unused",
        "SUPABASE_URL=http://localhost:1",
        "SUPABASE_PUBLISHABLE_KEY=unused",
        "GOOGLE_MAPS_API_KEY=unused",
        "MONGO_URI=mongodb://localhost:1/unused",
        "linkride.privacy.hash-secret=e2e-secret",
        "linkride.operators=" + RideJourneyEndToEndTest.OPERATOR
})
class RideJourneyEndToEndTest {

    static final String OPERATOR = "0a000000-0000-0000-0000-000000000001";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
            .withInitScript("e2e-baseline.sql");

    @LocalServerPort
    private int port;
    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private CollegeAdminRepository adminRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CollegeRepository collegeRepository;
    @Autowired
    private VehicleRepository vehicleRepository;
    @Autowired
    private RideRepository rideRepository;
    @MockitoBean
    private JwtService jwtService;
    @MockitoBean
    private OtpNotificationService otpNotificationService;
    @MockitoBean
    private SupabaseAccounts supabaseAccounts;
    @MockitoBean
    private com.linkride.backend.account.PhotoStorage photoStorage;
    @Autowired
    private RestrictionHolds restrictionHolds;
    @Autowired
    private CommuteGenerator commuteGenerator;

    /** In these tests a user's bearer token is simply their user id. */
    @BeforeEach
    void stubTokens() {
        when(jwtService.validateAndExtractClaims(anyString())).thenAnswer(call -> {
            Claims claims = Jwts.claims().subject(call.getArgument(0)).build();
            return claims;
        });
        when(jwtService.extractUserId(anyString())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void wholeRide_withMidRoutePickupAndNoShow() throws Exception {
        String driver = newUser("Driver", "9100000001");
        String boardsAtStart = newUser("Early", "9100000002");
        String boardsMidway = newUser("Midway", "9100000003");
        String neverShows = newUser("Absent", "9100000004");
        String outsider = newUser("Outsider", "9100000005");
        String otherCollege = newUserAt(secondCollege(), "Elsewhere", "9100000006");
        giveVerifiedCar(driver);

        OffsetDateTime departure = OffsetDateTime.now().plusMinutes(10);
        String rideId = ok(post(driver, "/api/v1/rides", Map.of(
                "pickup", place("Start", 12.9232, 77.4652),
                "destination", place("Campus", 12.9232, 77.50065),
                "departureTime", departure.toString(),
                "offeredSeats", 3))).get("rideId").asText();

        List<RoutePoint> route = rideRepository.findById(UUID.fromString(rideId)).orElseThrow()
                .getRouteGeometry().points();
        RoutePoint start = route.get(0);
        RoutePoint midway = route.get(4);
        RoutePoint later = route.get(7);
        RoutePoint end = route.get(route.size() - 1);

        JsonNode search = ok(post(boardsMidway, "/api/v1/rides/search", Map.of(
                "origin", place("Midway", midway.lat(), midway.lng()),
                "destination", place("End", end.lat(), end.lng()),
                "desiredDepartureTime", departure.toString(),
                "passengerCount", 1)));
        assertThat(search.toString()).contains(rideId);

        JsonNode board = ok(get(boardsMidway, "/api/v1/board?direction=TO_CAMPUS"));
        assertThat(board.get(0).get("rideId").asText()).isEqualTo(rideId);
        assertThat(board.toString()).doesNotContain("9100000001");
        assertThat(ok(get(boardsMidway, "/api/v1/board?direction=FROM_CAMPUS")).size()).isZero();
        assertThat(ok(get(otherCollege, "/api/v1/board?direction=TO_CAMPUS")).size()).isZero();
        assertThat(get(boardsMidway, "/api/v1/board?direction=SIDEWAYS").getStatusCode().value()).isEqualTo(400);

        // The wall: the same trip, asked for by a student of another college.
        assertThat(ok(post(otherCollege, "/api/v1/rides/search", Map.of(
                "origin", place("Midway", midway.lat(), midway.lng()),
                "destination", place("End", end.lat(), end.lng()),
                "desiredDepartureTime", departure.toString(),
                "passengerCount", 1))).toString()).doesNotContain(rideId);
        assertThat(post(otherCollege, "/api/v1/rides/" + rideId + "/bookings", Map.of(
                "seatsRequested", 1,
                "pickup", Map.of("latitude", midway.lat(), "longitude", midway.lng()),
                "drop", Map.of("latitude", end.lat(), "longitude", end.lng())))
                .getStatusCode().value()).isEqualTo(404);

        String earlyBooking = bookAndAccept(driver, boardsAtStart, rideId, start, end);
        String midwayBooking = bookAndAccept(driver, boardsMidway, rideId, midway, end);
        String absentBooking = bookAndAccept(driver, neverShows, rideId, later, end);

        JsonNode mine = ok(get(boardsMidway, "/api/v1/bookings/" + midwayBooking));
        assertThat(mine.get("fareEstimate").asInt()).isPositive();
        assertThat(mine.get("ride").get("driverPhone").asText()).isEqualTo("9100000001");

        String qr = ok(post(driver, "/api/v1/bookings/" + earlyBooking + "/boarding/qr", null)).get("token").asText();
        ok(post(boardsAtStart, "/api/v1/boarding/check-in", Map.of("token", qr)));
        ok(post(driver, "/api/v1/rides/" + rideId + "/start", null));
        assertThat(status(driver, midwayBooking)).isEqualTo("ACCEPTED");
        assertThat(status(driver, absentBooking)).isEqualTo("ACCEPTED");

        BlockingQueue<Map<?, ?>> riderMessages = listen(boardsMidway);
        BlockingQueue<Map<?, ?>> outsiderMessages = listen(outsider);
        BlockingQueue<Map<?, ?>> snoopMessages = listen(otherCollege, "/queue/**");
        Thread.sleep(500); // let the subscriptions register before the first broadcast

        Instant firstFix = Instant.now().minusSeconds(110);
        List<double[]> fixes = fixesUpToPickup(route, 4);
        for (int i = 0; i < fixes.size(); i++) {
            ok(post(driver, "/api/v1/rides/" + rideId + "/location", Map.of(
                    "latitude", fixes.get(i)[0],
                    "longitude", fixes.get(i)[1],
                    "recordedAt", firstFix.plusSeconds(20L * i).toString())));
        }

        Map<?, ?> pushed = riderMessages.poll(10, TimeUnit.SECONDS);
        assertThat(pushed).isNotNull();
        assertThat(pushed.get("bookingId")).isEqualTo(midwayBooking);
        assertThat(pushed.get("eta")).isNotNull();
        assertThat(outsiderMessages.poll(2, TimeUnit.SECONDS)).isNull();
        assertThat(snoopMessages).isEmpty();

        // Notifications are written asynchronously after the location request commits.
        Thread.sleep(2000);
        String inbox = ok(get(boardsMidway, "/api/v1/notifications?size=100")).toString();
        assertThat(inbox).containsOnlyOnce("RIDE_DRIVER_APPROACHING_PICKUP");
        assertThat(inbox).containsOnlyOnce("RIDE_DRIVER_ARRIVED_PICKUP");

        ok(post(driver, "/api/v1/bookings/" + midwayBooking + "/boarding/otp", null));
        ArgumentCaptor<String> otp = ArgumentCaptor.forClass(String.class);
        verify(otpNotificationService).sendOtp(any(User.class), otp.capture());
        ok(post(driver, "/api/v1/bookings/" + midwayBooking + "/boarding/otp/verify", Map.of("otp", otp.getValue())));
        ok(post(driver, "/api/v1/bookings/" + absentBooking + "/boarding/no-show", null));

        assertThat(post(outsider, "/api/v1/rides/" + rideId + "/location", Map.of(
                "latitude", end.lat(), "longitude", end.lng(), "recordedAt", Instant.now().toString()))
                .getStatusCode().value()).isEqualTo(403);

        ok(post(driver, "/api/v1/rides/" + rideId + "/complete", null));
        assertThat(status(driver, earlyBooking)).isEqualTo("COMPLETED");
        assertThat(status(driver, midwayBooking)).isEqualTo("COMPLETED");
        assertThat(status(driver, absentBooking)).isEqualTo("NO_SHOW");
        assertThat(get(driver, "/api/v1/rides/" + rideId + "/tracking").getStatusCode().value()).isEqualTo(404);
        assertThat(post(driver, "/api/v1/bookings/" + absentBooking + "/boarding/qr", null)
                .getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void safety_fromVehicleApprovalToReportToReinstate() {
        String driver = newUser("Dana", "9200000001");
        String rider = newUser("Ravi", "9200000002");
        String admin = newUser("Admin", "9200000003");
        CollegeAdmin adminRow = new CollegeAdmin();
        adminRow.setUserId(UUID.fromString(admin));
        adminRow.setCollegeId(collegeRepository.findByEmailDomain("rvce.edu.in").orElseThrow().getCollegeId());
        adminRepository.save(adminRow);

        String carId = ok(post(driver, "/api/v1/vehicles", Map.of(
                "numberPlate", "KA05XY9999", "carMake", "Tata", "carModel", "Nexon", "noOfSeats", 4)))
                .get("carId").asText();
        Map<String, Object> ride = Map.of(
                "pickup", place("Home", 12.9232, 77.4652),
                "destination", place("Campus", 12.9232, 77.50065),
                "departureTime", OffsetDateTime.now().plusHours(3).toString(),
                "offeredSeats", 3);

        assertThat(post(driver, "/api/v1/rides", ride).getStatusCode().value()).isEqualTo(403);
        assertThat(get(driver, "/api/v1/admin/vehicles").getStatusCode().value()).isEqualTo(403);
        assertThat(ok(get(admin, "/api/v1/admin/vehicles")).toString()).contains(carId);
        ok(post(admin, "/api/v1/admin/vehicles/" + carId + "/approve", null));
        String rideId = ok(post(driver, "/api/v1/rides", ride)).get("rideId").asText();

        List<RoutePoint> route = rideRepository.findById(UUID.fromString(rideId)).orElseThrow()
                .getRouteGeometry().points();
        String bookingId = bookAndAccept(driver, rider, rideId, route.get(0), route.get(route.size() - 1));
        assertThat(ok(get(rider, "/api/v1/board?direction=TO_CAMPUS")).toString()).contains(rideId);

        ok(post(rider, "/api/v1/reports", Map.of("bookingId", bookingId, "reason", "Drove dangerously")));
        assertThat(status(rider, bookingId)).isEqualTo("CANCELLED");
        assertThat(ok(get(rider, "/api/v1/board?direction=TO_CAMPUS")).toString()).doesNotContain(rideId);
        assertThat(post(rider, "/api/v1/rides/" + rideId + "/bookings", Map.of(
                "seatsRequested", 1,
                "pickup", Map.of("latitude", route.get(0).lat(), "longitude", route.get(0).lng()),
                "drop", Map.of("latitude", 12.9232, "longitude", 77.50065))).getStatusCode().value()).isEqualTo(404);

        JsonNode reports = ok(get(admin, "/api/v1/admin/reports"));
        String reportId = reports.get(0).get("reportId").asText();
        assertThat(reports.get(0).get("reportedId").asText()).isEqualTo(driver);
        assertThat(ok(get(admin, "/api/v1/admin/reports/" + reportId)).get("trip").get("rideId").asText())
                .isEqualTo(rideId);
        ok(post(admin, "/api/v1/admin/reports/" + reportId + "/close", Map.of("status", "ACTIONED")));

        assertThat(ok(get(admin, "/api/v1/admin/stats")).get("studentsSignedUp").asInt()).isPositive();
        assertThat(get(rider, "/api/v1/admin/stats").getStatusCode().value()).isEqualTo(403);
        ok(post(admin, "/api/v1/admin/announcements", Map.of("title", "Holiday", "body", "x".repeat(1000))));
        assertThat(ok(get(rider, "/api/v1/notifications?size=100")).toString()).contains("COLLEGE_ANNOUNCEMENT");
        assertThat(post(admin, "/api/v1/admin/announcements", Map.of("title", "", "body", "text"))
                .getStatusCode().value()).isEqualTo(400);
        assertThat(post(admin, "/api/v1/admin/announcements", Map.of("title", "Long", "body", "x".repeat(1001)))
                .getStatusCode().value()).isEqualTo(400);

        ok(post(admin, "/api/v1/admin/students/" + driver + "/block", null));
        assertThat(rideRepository.findById(UUID.fromString(rideId)).orElseThrow().getStatus())
                .isEqualTo(RideStatus.CANCELLED);
        assertThat(post(driver, "/api/v1/rides", ride).getStatusCode().value()).isEqualTo(403);
        ok(get(driver, "/api/v1/bookings/" + bookingId));

        ok(post(admin, "/api/v1/admin/students/" + driver + "/reinstate", null));
        ok(post(driver, "/api/v1/rides", ride));
        ok(post(admin, "/api/v1/admin/students/" + driver + "/suspend",
                Map.of("until", OffsetDateTime.now().plusDays(7).toString())));
        assertThat(post(driver, "/api/v1/rides", ride).getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void riderSafety_tripLinkSosSameGenderAndCoRiderReports() {
        String driver = newUser("Meera", "9400000001");
        String first = newUser("Nisha", "9400000002");
        String second = newUser("Kiran", "9400000003");
        String man = newUser("Arjun", "9400000004");
        String admin = newUser("Principal", "9400000005");
        String warden = newUser("Matron", "9400000006");
        CollegeAdmin adminRow = new CollegeAdmin();
        adminRow.setUserId(UUID.fromString(admin));
        adminRow.setCollegeId(collegeRepository.findByEmailDomain("rvce.edu.in").orElseThrow().getCollegeId());
        adminRepository.save(adminRow);
        Vehicle car = new Vehicle();
        car.setOwner(userRepository.findById(UUID.fromString(driver)).orElseThrow());
        car.setNumberPlate("KA41SF0001");
        car.setCarMake("Tata");
        car.setCarModel("Tiago");
        car.setNoOfSeats(4);
        car.setIsVerified(true);
        vehicleRepository.save(car);

        Map<String, Object> offer = new HashMap<>(Map.of(
                "pickup", place("Home", 12.9232, 77.4652),
                "destination", place("Campus", 12.9232, 77.50065),
                "departureTime", OffsetDateTime.now().plusHours(2).toString(),
                "offeredSeats", 3,
                "sameGenderOnly", true));
        assertThat(post(driver, "/api/v1/rides", offer).getStatusCode().value()).isEqualTo(400);
        for (String woman : List.of(driver, first, second)) {
            ok(exchange(woman, HttpMethod.PUT, "/api/v1/safety/gender", Map.of("gender", "female")));
        }
        assertThat(exchange(first, HttpMethod.PUT, "/api/v1/safety/gender", Map.of("gender", "male"))
                .getStatusCode().value()).isEqualTo(409);
        String rideId = ok(post(driver, "/api/v1/rides", offer)).get("rideId").asText();
        List<RoutePoint> route = rideRepository.findById(UUID.fromString(rideId)).orElseThrow()
                .getRouteGeometry().points();
        RoutePoint start = route.get(0);
        RoutePoint end = route.get(route.size() - 1);

        // Unknown gender: not on the board, not in search, not bookable.
        assertThat(ok(get(man, "/api/v1/board?direction=TO_CAMPUS")).toString()).doesNotContain(rideId);
        assertThat(ok(post(man, "/api/v1/rides/search", Map.of(
                "origin", place("Start", start.lat(), start.lng()),
                "destination", place("End", end.lat(), end.lng()),
                "desiredDepartureTime", offer.get("departureTime"),
                "passengerCount", 1))).toString()).doesNotContain(rideId);
        assertThat(post(man, "/api/v1/rides/" + rideId + "/bookings", Map.of(
                "seatsRequested", 1,
                "pickup", Map.of("latitude", start.lat(), "longitude", start.lng()),
                "drop", Map.of("latitude", end.lat(), "longitude", end.lng())))
                .getStatusCode().value()).isEqualTo(404);
        assertThat(ok(get(first, "/api/v1/board?direction=TO_CAMPUS")).toString()).contains(rideId);

        String firstBooking = bookAndAccept(driver, first, rideId, start, end);
        String secondBooking = bookAndAccept(driver, second, rideId, start, end);

        ok(exchange(first, HttpMethod.PUT, "/api/v1/safety/trusted-contact",
                Map.of("name", "Amma", "phone", "+91 98450 00000")));
        assertThat(ok(get(first, "/api/v1/safety/trusted-contact")).get("name").asText()).isEqualTo("Amma");

        String path = ok(post(first, "/api/v1/rides/" + rideId + "/trip-link", null)).get("path").asText();
        assertThat(post(man, "/api/v1/rides/" + rideId + "/trip-link", null).getStatusCode().value())
                .isEqualTo(404);
        JsonNode beforeStart = ok(rest.getForEntity(path, JsonNode.class));
        assertThat(beforeStart.get("driverName").asText()).isEqualTo("Meera");
        assertThat(beforeStart.get("vehiclePlate").asText()).isEqualTo("KA41SF0001");
        assertThat(beforeStart.get("location").isNull()).isTrue();
        assertThat(beforeStart.toString()).doesNotContain("9400000001");
        assertThat(post(first, "/api/v1/rides/" + rideId + "/sos", null).getStatusCode().value()).isEqualTo(409);

        ok(exchange(admin, HttpMethod.PUT, "/api/v1/admin/safety-contact", Map.of("email", "Matron@rvce.edu.in")));
        assertThat(get(first, "/api/v1/admin/sos").getStatusCode().value()).isEqualTo(403);
        // Both board, so that the report below leaves them finishing this trip.
        for (String booking : List.of(firstBooking, secondBooking)) {
            String code = ok(post(driver, "/api/v1/bookings/" + booking + "/boarding/qr", null)).get("token").asText();
            ok(post(booking.equals(firstBooking) ? first : second, "/api/v1/boarding/check-in", Map.of("token", code)));
        }
        ok(post(driver, "/api/v1/rides/" + rideId + "/start", null));
        ok(post(driver, "/api/v1/rides/" + rideId + "/location", Map.of(
                "latitude", start.lat(), "longitude", start.lng(), "recordedAt", Instant.now().toString())));
        assertThat(ok(rest.getForEntity(path, JsonNode.class)).get("location").get("latitude").asDouble())
                .isEqualTo(start.lat());

        JsonNode receipt = ok(post(first, "/api/v1/rides/" + rideId + "/sos",
                Map.of("latitude", start.lat(), "longitude", start.lng())));
        // Every admin of the college (other tests here add some too), plus the safety contact.
        assertThat(receipt.get("peopleAlerted").asInt())
                .isEqualTo(adminRepository.findByCollegeId(adminRow.getCollegeId()).size() + 1);
        for (String alerted : List.of(admin, warden)) {
            eventuallyInbox(alerted, "SOS_RAISED");
        }
        JsonNode events = ok(get(admin, "/api/v1/admin/sos"));
        assertThat(events.get(0).get("rideId").asText()).isEqualTo(rideId);
        assertThat(events.get(0).get("raisedBy").get("name").asText()).isEqualTo("Nisha");
        assertThat(events.get(0).get("currentDriverLocation").get("latitude").asDouble()).isEqualTo(start.lat());

        JsonNode coRiders = ok(get(first, "/api/v1/rides/" + rideId + "/co-riders"));
        assertThat(coRiders.size()).isEqualTo(1);
        assertThat(coRiders.get(0).get("bookingId").asText()).isEqualTo(secondBooking);
        ok(post(first, "/api/v1/reports", Map.of("bookingId", secondBooking, "reason", "Harassed me")));
        assertThat(ok(get(admin, "/api/v1/admin/reports")).toString()).contains(second);
        assertThat(ok(get(first, "/api/v1/rides/" + rideId + "/co-riders")).size()).isZero();
        assertThat(status(driver, firstBooking)).isEqualTo("CHECKED_IN");

        ok(post(driver, "/api/v1/rides/" + rideId + "/complete", null));
        jdbc.update("UPDATE rides SET ended_at = now() - interval '31 minutes' WHERE ride_id = ?::uuid", rideId);
        assertThat(rest.getForEntity(path, JsonNode.class).getStatusCode().value()).isEqualTo(404);

        when(supabaseAccounts.passwordIsCorrect(anyString(), anyString())).thenReturn(true);
        ok(exchange(first, HttpMethod.DELETE, "/api/v1/account", Map.of("password", "secret")));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM trusted_contacts WHERE user_id = ?::uuid",
                Integer.class, first)).isZero();
        assertThat(jdbc.queryForObject("SELECT raiser_lat FROM sos_events WHERE raised_by = ?::uuid",
                Double.class, first)).isNull();
        for (String table : List.of("trusted_contacts", "trip_links", "sos_events")) {
            assertThat(jdbc.queryForObject("SELECT relrowsecurity FROM pg_class WHERE relname = ?",
                    Boolean.class, table)).as(table).isTrue();
        }
    }

    private void eventuallyInbox(String userId, String type) {
        long deadline = System.currentTimeMillis() + 10_000;
        String inbox;
        do {
            inbox = ok(get(userId, "/api/v1/notifications?size=100")).toString();
        } while (!inbox.contains(type) && System.currentTimeMillis() < deadline);
        assertThat(inbox).contains(type);
    }

    @Test
    void commute_postsItselfOnce_pausesStops_andKeepsTheRiderRecord() throws Exception {
        String driver = newUser("Weekly", "9500000001");
        String rider = newUser("Regular", "9500000002");
        giveCar(driver, "KA01CM0001");

        OffsetDateTime departure = OffsetDateTime.now().plusHours(1).truncatedTo(ChronoUnit.SECONDS);
        Map<String, Object> request = Map.of(
                "pickup", place("Home", 12.9232, 77.4652),
                "destination", place("Campus", 12.9232, 77.50065),
                "departureTime", departure.toString(),
                "offeredSeats", 3,
                "repeatSchedule", Map.of("frequency", "DAILY"));
        String first = ok(post(driver, "/api/v1/rides", request)).get("rideId").asText();

        OffsetDateTime now = OffsetDateTime.now();
        commuteGenerator.generate(now);
        List<String> posted = ridesOf(driver);
        assertThat(posted).hasSize(3); // the posted ride and the next two days inside three days
        commuteGenerator.generate(now);
        assertThat(ridesOf(driver)).isEqualTo(posted);

        List<RoutePoint> route = rideRepository.findById(UUID.fromString(first)).orElseThrow()
                .getRouteGeometry().points();
        RoutePoint from = route.get(0);
        RoutePoint to = route.get(route.size() - 1);

        // Pulling out an hour before departure is late; a ride a day away is not.
        for (String rideId : posted.subList(0, 2)) {
            String booking = bookAndAccept(driver, rider, rideId, from, to);
            jdbc.update("UPDATE bookings SET decided_at = now() - interval '2 days' WHERE booking_id = ?::uuid",
                    booking);
            ok(post(rider, "/api/v1/bookings/" + booking + "/cancel", null));
        }
        Map<String, Object> seat = Map.of(
                "seatsRequested", 1,
                "pickup", Map.of("latitude", from.lat(), "longitude", from.lng()),
                "drop", Map.of("latitude", to.lat(), "longitude", to.lng()));
        String pending = ok(post(rider, "/api/v1/rides/" + first + "/bookings", seat)).get("bookingId").asText();
        JsonNode record = ok(get(driver, "/api/v1/rides/" + first + "/bookings?status=PENDING"))
                .get(0).get("riderRecord");
        assertThat(record.get("lateCancellations").asInt()).isEqualTo(1);
        assertThat(record.get("noShows").asInt()).isZero();
        assertThat(ok(get(driver, "/api/v1/bookings/" + pending)).get("riderRecord").isNull()).isFalse();
        assertThat(ok(get(rider, "/api/v1/bookings/" + pending)).get("riderRecord").isNull()).isTrue();

        // A follow-up only once the ride is finished, and only once.
        ok(post(driver, "/api/v1/bookings/" + pending + "/accept", null));
        Map<String, String> followUp = Map.of("kind", "ITEM_LEFT_BEHIND", "message", "A blue bottle");
        String followUpPath = "/api/v1/bookings/" + pending + "/follow-up";
        assertThat(post(rider, followUpPath, followUp).getStatusCode().value()).isEqualTo(409);
        String qr = ok(post(driver, "/api/v1/bookings/" + pending + "/boarding/qr", null)).get("token").asText();
        ok(post(rider, "/api/v1/boarding/check-in", Map.of("token", qr)));
        ok(post(driver, "/api/v1/rides/" + first + "/start", null));
        ok(post(driver, "/api/v1/rides/" + first + "/complete", null));
        ok(post(rider, followUpPath, followUp));
        assertThat(post(rider, followUpPath, followUp).getStatusCode().value()).isEqualTo(409);
        Thread.sleep(2000); // notifications are written asynchronously
        assertThat(ok(get(driver, "/api/v1/notifications?size=100")).toString())
                .contains("RIDE_FOLLOW_UP", "Regular: A blue bottle");

        // A holiday cancels what was already posted for those days.
        LocalDate lastDay = departure.plusDays(2).atZoneSameInstant(ZoneId.of("Asia/Kolkata")).toLocalDate();
        String pauseId = ok(post(driver, "/api/v1/schedules/" + first + "/pauses",
                Map.of("from", lastDay.toString(), "to", lastDay.toString()))).get("pauseId").asText();
        assertThat(rideRepository.findById(UUID.fromString(posted.get(2))).orElseThrow().getStatus())
                .isEqualTo(RideStatus.CANCELLED);
        assertThat(ok(get(driver, "/api/v1/schedules")).get(0).get("pauses").get(0).get("pauseId").asText())
                .isEqualTo(pauseId);
        ok(exchange(driver, HttpMethod.DELETE, "/api/v1/schedules/" + first + "/pauses/" + pauseId, null));

        ok(post(driver, "/api/v1/schedules/" + first + "/stop", null));
        assertThat(ok(get(driver, "/api/v1/schedules")).size()).isZero();
        commuteGenerator.generate(now.plusDays(2));
        assertThat(ridesOf(driver)).hasSize(3);
        for (String table : List.of("schedule_occurrences", "schedule_pauses", "ride_follow_ups")) {
            assertThat(jdbc.queryForObject("SELECT relrowsecurity FROM pg_class WHERE oid = ?::regclass",
                    Boolean.class, table)).isTrue();
        }
    }

    @Test
    void students_adminsManageThem_andEveryChangeIsLogged() {
        College own = thirdCollege(); // its own college, so no other test adds owners to it
        String owner = newUserAt(own, "Owen", "9600000001");
        String deputy = newUserAt(own, "Deputy", "9600000002");
        String grad = newUserAt(own, "Grad", "9600000003");
        String rider = newUserAt(own, "Junior", "9600000004");
        String outsider = newUser("Faraway", "9600000005");
        // Inserted as by hand, without saying who owns: the database makes them an owner.
        jdbc.update("INSERT INTO college_admins (user_id, college_id) "
                + "SELECT id, college_id FROM users WHERE id = ?::uuid", owner);
        String carId = ok(post(grad, "/api/v1/vehicles", Map.of(
                "numberPlate", "KA11GR2222", "carMake", "Tata", "carModel", "Tiago", "noOfSeats", 4)))
                .get("carId").asText();

        ok(post(owner, "/api/v1/admin/admins", Map.of("email", "deputy@managed.edu")));
        assertThat(ok(get(deputy, "/api/v1/admin/admins")).toString()).contains(owner, deputy);
        assertThat(post(deputy, "/api/v1/admin/admins", Map.of("email", "junior@managed.edu"))
                .getStatusCode().value()).isEqualTo(403);
        assertThat(get(rider, "/api/v1/admin/students").getStatusCode().value()).isEqualTo(403);
        ok(post(deputy, "/api/v1/admin/vehicles/" + carId + "/approve", null));

        String rideId = ok(post(grad, "/api/v1/rides", Map.of(
                "pickup", place("Home", 12.9232, 77.4652),
                "destination", place("Campus", 12.9232, 77.50065),
                "departureTime", OffsetDateTime.now().plusHours(6).toString(),
                "offeredSeats", 3))).get("rideId").asText();
        List<RoutePoint> route = rideRepository.findById(UUID.fromString(rideId)).orElseThrow()
                .getRouteGeometry().points();
        String bookingId = bookAndAccept(grad, rider, rideId, route.get(0), route.get(route.size() - 1));

        JsonNode found = ok(get(deputy, "/api/v1/admin/students?q=GRAD@&size=5"));
        assertThat(found.get("content").get(0).get("studentId").asText()).isEqualTo(grad);
        assertThat(found.toString()).doesNotContain("9600000003");

        JsonNode result = ok(post(deputy, "/api/v1/admin/students/remove",
                Map.of("emails", List.of("grad@managed.edu", "faraway@rvce.edu.in", "junior@managed.edu"))));
        assertThat(result.get("removed").get(0).asText()).isEqualTo("grad@managed.edu");
        // The driver and their own passenger leave in the same upload.
        assertThat(result.get("removed").get(1).asText()).isEqualTo("junior@managed.edu");
        assertThat(result.get("notFound").get(0).asText()).isEqualTo("faraway@rvce.edu.in");
        assertThat(get(outsider, "/api/v1/notifications").getStatusCode().value()).isEqualTo(200);
        assertThat(get(grad, "/api/v1/notifications").getStatusCode().value()).isEqualTo(401);
        assertThat(jdbc.queryForObject("SELECT status FROM bookings WHERE booking_id = ?::uuid",
                String.class, bookingId)).isEqualTo("CANCELLED");

        assertThat(exchange(deputy, HttpMethod.DELETE, "/api/v1/admin/admins/" + owner, null)
                .getStatusCode().value()).isEqualTo(403);
        assertThat(exchange(owner, HttpMethod.DELETE, "/api/v1/admin/admins/" + owner, null)
                .getStatusCode().value()).isEqualTo(409);
        assertThat(exchange(owner, HttpMethod.DELETE, "/api/v1/admin/admins/" + deputy, null)
                .getStatusCode().value()).isEqualTo(204);

        String log = ok(get(owner, "/api/v1/admin/log?size=100")).toString();
        assertThat(log).contains("ADMIN_ADDED", "VEHICLE_APPROVED", "STUDENT_REMOVED", "ADMIN_REMOVED", "Deputy");
        assertThat(get(deputy, "/api/v1/admin/log").getStatusCode().value()).isEqualTo(403);
        assertThat(jdbc.queryForObject(
                "SELECT relrowsecurity FROM pg_class WHERE oid = 'public.admin_actions'::regclass",
                Boolean.class)).isTrue();
    }

    /** A second college, added and run through the API alone. */
    @Test
    void runningACollege_fromOnboardingToARideToTheLicenceEnding() throws Exception {
        String rvceStudent = newUser("Rvcian", "9700000001");
        Map<String, Object> newCollege = Map.of(
                "name", "Third Institute", "emailDomain", "third.edu", "campusLat", 13.0, "campusLng", 77.6);
        assertThat(post(rvceStudent, "/api/v1/operator/colleges", newCollege).getStatusCode().value()).isEqualTo(403);
        String collegeId = ok(post(OPERATOR, "/api/v1/operator/colleges", newCollege)).get("collegeId").asText();
        String collegePath = "/api/v1/operator/colleges/" + collegeId;

        College college = collegeRepository.findByEmailDomain("third.edu").orElseThrow();
        String admin = newUserAt(college, "Principal", "9700000002");
        String driver = newUserAt(college, "Driven", "9700000003");
        String rider = newUserAt(college, "Ridden", "9700000004");
        assertThat(post(OPERATOR, collegePath + "/admins", Map.of("email", "principal@third.edu"))
                .getStatusCode().value()).isEqualTo(201);

        // A gate 2 km from the campus point: only the setting makes a ride there a commute.
        Map<String, Object> settings = new HashMap<>();
        settings.put("campusGates", List.of(Map.of("name", "North gate", "latitude", 13.02, "longitude", 77.6)));
        settings.put("radiusMeters", 500);
        settings.put("staffEmailDomains", List.of("staff.third.edu"));
        settings.put("fareCostPerKm", 12);
        settings.put("staffAllowed", true);
        String settingsPath = "/api/v1/admin/college/settings";
        ok(exchange(OPERATOR, HttpMethod.PUT, collegePath, Map.of("name", "Third Institute",
                "emailDomain", "third.edu", "campusLat", 13.0, "campusLng", 77.6,
                "staffEmailDomains", List.of("staff.third.edu"))));
        assertThat(exchange(rider, HttpMethod.PUT, settingsPath, settings).getStatusCode().value()).isEqualTo(403);
        ok(exchange(admin, HttpMethod.PUT, settingsPath, settings));
        assertThat(ok(get(admin, settingsPath)).get("campusGates").get(0).get("name").asText())
                .isEqualTo("North gate");

        String carId = ok(post(driver, "/api/v1/vehicles", Map.of(
                "numberPlate", "KA04TH0001", "carMake", "Tata", "carModel", "Altroz", "noOfSeats", 4)))
                .get("carId").asText();
        ok(post(admin, "/api/v1/admin/vehicles/" + carId + "/approve", null));
        Map<String, Object> ride = Map.of(
                "pickup", place("Home", 13.02, 77.55),
                "destination", place("North gate", 13.02, 77.6),
                "departureTime", OffsetDateTime.now().plusHours(2).toString(),
                "offeredSeats", 3);
        String rideId = ok(post(driver, "/api/v1/rides", ride)).get("rideId").asText();
        assertThat(ok(get(rider, "/api/v1/board?direction=TO_CAMPUS")).toString()).contains(rideId);
        assertThat(ok(get(rvceStudent, "/api/v1/board?direction=TO_CAMPUS")).toString()).doesNotContain(rideId);

        List<RoutePoint> route = rideRepository.findById(UUID.fromString(rideId)).orElseThrow()
                .getRouteGeometry().points();
        String bookingId = bookAndAccept(driver, rider, rideId, route.get(0), route.get(route.size() - 1));
        int fare = ok(get(rider, "/api/v1/bookings/" + bookingId)).get("fareEstimate").asInt();
        settings.put("fareCostPerKm", 24);
        ok(exchange(admin, HttpMethod.PUT, settingsPath, settings));
        assertThat(ok(get(rider, "/api/v1/bookings/" + bookingId)).get("fareEstimate").asInt())
                .isBetween(2 * fare - 1, 2 * fare + 1);
        ok(post(driver, "/api/v1/rides/" + rideId + "/start", null));
        ok(post(driver, "/api/v1/rides/" + rideId + "/complete", null));

        // The licence: warned, then shut out with history intact, then let back in.
        LocalDate today = LocalDate.now(College.ZONE);
        ok(exchange(OPERATOR, HttpMethod.PUT, collegePath + "/licence",
                Map.of("endsOn", today.plusDays(5).toString())));
        assertThat(ok(get(rider, "/api/v1/notifications?size=100")).toString())
                .containsOnlyOnce("COLLEGE_LICENCE_ENDING");
        ok(exchange(OPERATOR, HttpMethod.PUT, collegePath + "/licence",
                Map.of("endsOn", today.minusDays(1).toString())));
        assertThat(get(rider, "/api/v1/board?direction=TO_CAMPUS").getStatusCode().value()).isEqualTo(403);
        assertThat(post(driver, "/api/v1/rides", ride).getStatusCode().value()).isEqualTo(403);
        ok(get(rider, "/api/v1/bookings/" + bookingId));
        ok(exchange(OPERATOR, HttpMethod.DELETE, collegePath + "/licence", null));
        ok(get(rider, "/api/v1/board?direction=TO_CAMPUS"));

        // Staff: closing the college to them cancels what they had coming and shuts them out.
        User teacher = userRepository.findById(UUID.fromString(driver)).orElseThrow();
        teacher.setStaff(true);
        userRepository.save(teacher);
        String laterRide = ok(post(driver, "/api/v1/rides", ride)).get("rideId").asText();
        String laterBooking = bookAndAccept(driver, rider, laterRide, route.get(0), route.get(route.size() - 1));
        settings.put("staffAllowed", false);
        ok(exchange(admin, HttpMethod.PUT, settingsPath, settings));
        assertThat(ok(get(admin, "/api/v1/admin/log")).toString()).contains("COLLEGE_SETTINGS_CHANGED");
        assertThat(status(rider, laterBooking)).isEqualTo("CANCELLED");
        assertThat(post(driver, "/api/v1/rides", ride).getStatusCode().value()).isEqualTo(403);
    }

    @Test
    void collegeSettingsTables_haveRowLevelSecurity() {
        for (String table : List.of("public.college_gates", "public.college_staff_domains")) {
            assertThat(jdbc.queryForObject(
                    "SELECT relrowsecurity FROM pg_class WHERE oid = ?::regclass", Boolean.class, table))
                    .as(table).isTrue();
        }
    }

    /** Supabase serves public tables over its own REST API; row security keeps that API out. */
    @Test
    void accounts_aBlockedStudentLeaves_andTheBlockFollowsThem() {
        when(supabaseAccounts.passwordIsCorrect(anyString(), anyString())).thenReturn(true);
        String driver = newUser("Leaver", "9300000001");
        String rider = newUser("Stayer", "9300000002");
        String admin = newUser("Warden", "9300000003");
        CollegeAdmin adminRow = new CollegeAdmin();
        adminRow.setUserId(UUID.fromString(admin));
        adminRow.setCollegeId(collegeRepository.findByEmailDomain("rvce.edu.in").orElseThrow().getCollegeId());
        adminRepository.save(adminRow);
        String carId = ok(post(driver, "/api/v1/vehicles", Map.of(
                "numberPlate", "KA09ZZ1111", "carMake", "Tata", "carModel", "Punch", "noOfSeats", 4)))
                .get("carId").asText();
        ok(post(admin, "/api/v1/admin/vehicles/" + carId + "/approve", null));
        String rideId = ok(post(driver, "/api/v1/rides", Map.of(
                "pickup", place("Home", 12.9232, 77.4652),
                "destination", place("Campus", 12.9232, 77.50065),
                "departureTime", OffsetDateTime.now().plusHours(5).toString(),
                "offeredSeats", 3))).get("rideId").asText();
        List<RoutePoint> route = rideRepository.findById(UUID.fromString(rideId)).orElseThrow()
                .getRouteGeometry().points();
        String bookingId = bookAndAccept(driver, rider, rideId, route.get(0), route.get(route.size() - 1));
        ok(post(admin, "/api/v1/admin/students/" + driver + "/block", null));

        ok(exchange(driver, HttpMethod.DELETE, "/api/v1/account", Map.of("password", "secret")));

        verify(supabaseAccounts).deleteUser(UUID.fromString(driver));
        assertThat(get(driver, "/api/v1/notifications").getStatusCode().value()).isEqualTo(401);
        assertThat(status(rider, bookingId)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT full_name FROM users WHERE id = ?::uuid", String.class, driver))
                .isEqualTo("Deleted user");
        User again = new User();
        again.setCollege(collegeRepository.findByEmailDomain("rvce.edu.in").orElseThrow());
        again.setCollegeEmail("leaver@rvce.edu.in");
        again.setPhoneNumber("9300000001");
        restrictionHolds.apply(again);
        assertThat(again.isBlocked()).isTrue();

        ok(post(rider, "/api/v1/account/logout-all", null));
        assertThat(get(rider, "/api/v1/notifications").getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void rideTables_haveRowLevelSecurity() {
        for (String table : List.of("public.rides", "public.ride_waypoints")) {
            assertThat(jdbc.queryForObject(
                    "SELECT relrowsecurity FROM pg_class WHERE oid = ?::regclass", Boolean.class, table))
                    .as(table).isTrue();
        }
    }

    @Test
    void colleges_haveRowLevelSecurity() {
        assertThat(jdbc.queryForObject(
                "SELECT relrowsecurity FROM pg_class WHERE oid = 'public.colleges'::regclass", Boolean.class)).isTrue();
    }

    @Test
    void protectedEndpoint_withoutToken_is401() {
        assertThat(rest.getForEntity("/api/v1/bookings/mine", String.class).getStatusCode().value()).isEqualTo(401);
    }

    // ---- Fixes from the review of the four phases ----

    @Autowired
    private com.linkride.backend.commute.CommuteRepository commuteRepository;

    /** Its own college per test, so admins, rides and licences never leak between tests. */
    private College ownCollege(String domain) {
        College college = new College();
        college.setName(domain);
        college.setEmailDomain(domain);
        college.setCampusLat(12.9232);
        college.setCampusLng(77.50065);
        return collegeRepository.save(college);
    }

    private String ownerOf(College college, String name, String phone) {
        String id = newUserAt(college, name, phone);
        jdbc.update("INSERT INTO college_admins (user_id, college_id) "
                + "SELECT id, college_id FROM users WHERE id = ?::uuid", id);
        return id;
    }

    private String offer(String driver, java.time.Duration fromNow) {
        return ok(post(driver, "/api/v1/rides", Map.of(
                "pickup", place("Home", 12.9232, 77.4652),
                "destination", place("Campus", 12.9232, 77.50065),
                "departureTime", OffsetDateTime.now().plus(fromNow).toString(),
                "offeredSeats", 3))).get("rideId").asText();
    }

    private String seat(String driver, String rider, String rideId) {
        List<RoutePoint> route = rideRepository.findById(UUID.fromString(rideId)).orElseThrow()
                .getRouteGeometry().points();
        return bookAndAccept(driver, rider, rideId, route.get(0), route.get(route.size() - 1));
    }

    private void checkIn(String driver, String rider, String bookingId) {
        String code = ok(post(driver, "/api/v1/bookings/" + bookingId + "/boarding/qr", null)).get("token").asText();
        ok(post(rider, "/api/v1/boarding/check-in", Map.of("token", code)));
    }

    private int code(ResponseEntity<JsonNode> response) {
        return response.getStatusCode().value();
    }

    @Test
    void fix_deletingAndRejoining_keepsReportsAndGender() {
        when(supabaseAccounts.passwordIsCorrect(anyString(), anyString())).thenReturn(true);
        College college = ownCollege("rejoin.edu");
        String driver = newUserAt(college, "Asha", "8000000001");
        String bad = newUserAt(college, "Bala", "8000000002");
        giveCar(driver, "KA01RJ0001");
        ok(exchange(bad, HttpMethod.PUT, "/api/v1/safety/gender", Map.of("gender", "male")));
        String booking = seat(driver, bad, offer(driver, java.time.Duration.ofHours(5)));
        ok(post(driver, "/api/v1/reports", Map.of("bookingId", booking, "reason", "Rude")));
        ok(exchange(bad, HttpMethod.DELETE, "/api/v1/account", Map.of("password", "secret")));

        User again = new User();
        again.setId(UUID.randomUUID());
        again.setFullName("Bala");
        again.setCollege(college);
        again.setCollegeEmail("bala@rejoin.edu");
        again.setPhoneNumber("8000000002");
        again.setGender("female");
        restrictionHolds.apply(again);
        userRepository.save(again);
        restrictionHolds.relink(again);

        assertThat(again.getGender()).isEqualToIgnoringCase("male");
        String later = offer(driver, java.time.Duration.ofHours(8));
        assertThat(ok(get(again.getId().toString(), "/api/v1/board?direction=TO_CAMPUS")).toString())
                .doesNotContain(later);
    }

    @Test
    void fix_adminsCannotRestrictEachOtherOrReinstateThemselves() {
        College college = ownCollege("admins.edu");
        String owner = ownerOf(college, "Omar", "8000000011");
        String deputy = newUserAt(college, "Dev", "8000000012");
        ok(post(owner, "/api/v1/admin/admins", Map.of("email", "dev@admins.edu")));

        assertThat(code(post(deputy, "/api/v1/admin/students/" + owner + "/block", null))).isEqualTo(409);
        assertThat(code(post(deputy, "/api/v1/admin/students/" + owner + "/suspend",
                Map.of("until", OffsetDateTime.now().plusDays(3).toString())))).isEqualTo(409);
        assertThat(code(post(deputy, "/api/v1/admin/students/" + deputy + "/reinstate", null))).isEqualTo(409);
    }

    @Test
    void fix_someoneAlreadyInTheCarIsNotCutOff() {
        when(supabaseAccounts.passwordIsCorrect(anyString(), anyString())).thenReturn(true);
        College college = ownCollege("aboard.edu");
        String admin = ownerOf(college, "Aadmin", "8000000021");
        String driver = newUserAt(college, "Drew", "8000000022");
        String rider = newUserAt(college, "Ravi", "8000000023");
        giveCar(driver, "KA01AB0022");
        String rideId = offer(driver, java.time.Duration.ofMinutes(30));
        checkIn(driver, rider, seat(driver, rider, rideId));

        assertThat(code(exchange(rider, HttpMethod.DELETE, "/api/v1/account", Map.of("password", "x"))))
                .isEqualTo(409);
        assertThat(ok(post(admin, "/api/v1/admin/students/remove", Map.of("emails", List.of("ravi@aboard.edu"))))
                .get("removed").size()).isZero();
        assertThat(code(post(driver, "/api/v1/rides/" + rideId + "/cancel", null))).isEqualTo(409);
        ok(post(admin, "/api/v1/admin/students/" + driver + "/block", null));
        assertThat(jdbc.queryForObject("SELECT status FROM rides WHERE ride_id = ?::uuid", String.class, rideId))
                .isEqualTo("SCHEDULED");
    }

    @Test
    void fix_sosAndTripLinkOutliveTheRideByHalfAnHour() {
        College college = ownCollege("grace.edu");
        String driver = newUserAt(college, "Gita", "8000000031");
        String rider = newUserAt(college, "Hari", "8000000032");
        giveCar(driver, "KA01AB0032");
        String rideId = offer(driver, java.time.Duration.ofMinutes(30));
        checkIn(driver, rider, seat(driver, rider, rideId));
        String path = ok(post(rider, "/api/v1/rides/" + rideId + "/trip-link", null)).get("path").asText();
        ok(post(driver, "/api/v1/rides/" + rideId + "/start", null));
        ok(post(driver, "/api/v1/rides/" + rideId + "/complete", null));

        ok(post(rider, "/api/v1/rides/" + rideId + "/sos", null));
        assertThat(ok(rest.getForEntity(path, JsonNode.class)).get("status").asText()).isEqualTo("COMPLETED");

        jdbc.update("UPDATE rides SET ended_at = now() - interval '31 minutes' WHERE ride_id = ?::uuid", rideId);
        assertThat(code(post(rider, "/api/v1/rides/" + rideId + "/sos", null))).isEqualTo(409);
        assertThat(rest.getForEntity(path, JsonNode.class).getStatusCode().value()).isEqualTo(404);
    }

    /** A driver must not be able to silence a rider in the car by saying they never got in. */
    @Test
    void fix_aRiderMarkedNoShowKeepsSosAndTheTripLink() {
        College college = ownCollege("noshow.edu");
        String driver = newUserAt(college, "Wren", "8000000033");
        String rider = newUserAt(college, "Xia", "8000000034");
        giveCar(driver, "KA01AB0034");
        String rideId = offer(driver, java.time.Duration.ofMinutes(30));
        String booking = seat(driver, rider, rideId);
        String path = ok(post(rider, "/api/v1/rides/" + rideId + "/trip-link", null)).get("path").asText();
        ok(post(driver, "/api/v1/rides/" + rideId + "/start", null));
        ok(post(driver, "/api/v1/bookings/" + booking + "/boarding/no-show", null));

        ok(post(rider, "/api/v1/rides/" + rideId + "/sos", null));
        assertThat(ok(rest.getForEntity(path, JsonNode.class)).get("status").asText()).isEqualTo("IN_PROGRESS");
        ok(post(driver, "/api/v1/rides/" + rideId + "/complete", null));
        ok(post(rider, "/api/v1/rides/" + rideId + "/sos", null));

        jdbc.update("UPDATE rides SET ended_at = now() - interval '31 minutes' WHERE ride_id = ?::uuid", rideId);
        assertThat(code(post(rider, "/api/v1/rides/" + rideId + "/sos", null))).isEqualTo(409);
        assertThat(rest.getForEntity(path, JsonNode.class).getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void left_tripLinksExpireAndCanBeTakenBack() {
        College college = ownCollege("links.edu");
        String driver = newUserAt(college, "Yara", "8000000101");
        giveCar(driver, "KA01LF0101");
        String rideId = offer(driver, java.time.Duration.ofMinutes(30));
        String link = "/api/v1/rides/" + rideId + "/trip-link";
        String path = ok(post(driver, link, null)).get("path").asText();

        assertThat(code(exchange(driver, HttpMethod.DELETE, link, null))).isEqualTo(204);
        assertThat(rest.getForEntity(path, JsonNode.class).getStatusCode().value()).isEqualTo(404);

        path = ok(post(driver, link, null)).get("path").asText();
        // Never started, or never completed: the link must still die.
        jdbc.update("UPDATE rides SET departure_time = now() - interval '13 hours' WHERE ride_id = ?::uuid", rideId);
        assertThat(rest.getForEntity(path, JsonNode.class).getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void left_aSameGenderRideIsOneSeatPerPerson() {
        College college = ownCollege("oneseat.edu");
        String driver = newUserAt(college, "Zoya", "8000000111");
        String rider = newUserAt(college, "Anu", "8000000112");
        giveCar(driver, "KA01LF0111");
        for (String woman : List.of(driver, rider)) {
            ok(exchange(woman, HttpMethod.PUT, "/api/v1/safety/gender", Map.of("gender", "female")));
        }
        String rideId = ok(post(driver, "/api/v1/rides", Map.of(
                "pickup", place("Home", 12.9232, 77.4652),
                "destination", place("Campus", 12.9232, 77.50065),
                "departureTime", OffsetDateTime.now().plusHours(5).toString(),
                "offeredSeats", 3, "sameGenderOnly", true))).get("rideId").asText();
        List<RoutePoint> route = rideRepository.findById(UUID.fromString(rideId)).orElseThrow()
                .getRouteGeometry().points();
        RoutePoint end = route.get(route.size() - 1);

        assertThat(code(post(rider, "/api/v1/rides/" + rideId + "/bookings", Map.of(
                "seatsRequested", 2,
                "pickup", Map.of("latitude", route.get(0).lat(), "longitude", route.get(0).lng()),
                "drop", Map.of("latitude", end.lat(), "longitude", end.lng()))))).isEqualTo(409);
    }

    @Test
    void left_sosGoesOnlyToPeopleWhoShouldHaveIt() {
        College college = ownCollege("alerts.edu");
        ownerOf(college, "Badmin", "8000000121");
        String driver = ownerOf(college, "Cdriver", "8000000122"); // an admin, and the one being driven from
        String rider = newUserAt(college, "Dina", "8000000123");
        newUser("Stranger", "8000000124"); // another college's account
        jdbc.update("UPDATE colleges SET safety_contact_email = 'stranger@rvce.edu.in' WHERE college_id = ?",
                college.getCollegeId());
        giveCar(driver, "KA01LF0122");
        String rideId = offer(driver, java.time.Duration.ofMinutes(30));
        checkIn(driver, rider, seat(driver, rider, rideId));

        assertThat(ok(post(rider, "/api/v1/rides/" + rideId + "/sos", null)).get("peopleAlerted").asInt())
                .isEqualTo(1);
    }

    @Test
    void left_removedAndSuspendedPeopleDoNotGetThrough() {
        College college = ownCollege("gates.edu");
        String admin = ownerOf(college, "Eadmin", "8000000131");
        String driver = newUserAt(college, "Fay", "8000000132");
        String rider = newUserAt(college, "Gus", "8000000133");
        giveCar(driver, "KA01LF0132");

        // A suspension that ends before the ride leaves it standing, but the driver cannot take riders yet.
        String rideId = offer(driver, java.time.Duration.ofDays(5));
        List<RoutePoint> route = rideRepository.findById(UUID.fromString(rideId)).orElseThrow()
                .getRouteGeometry().points();
        RoutePoint end = route.get(route.size() - 1);
        String pending = ok(post(rider, "/api/v1/rides/" + rideId + "/bookings", Map.of(
                "seatsRequested", 1,
                "pickup", Map.of("latitude", route.get(0).lat(), "longitude", route.get(0).lng()),
                "drop", Map.of("latitude", end.lat(), "longitude", end.lng())))).get("bookingId").asText();
        ok(post(admin, "/api/v1/admin/students/" + driver + "/suspend",
                Map.of("until", OffsetDateTime.now().plusDays(1).toString())));
        assertThat(code(post(driver, "/api/v1/bookings/" + pending + "/accept", null))).isEqualTo(403);

        // No follow-up to someone the college removed.
        ok(post(admin, "/api/v1/admin/students/" + driver + "/reinstate", null));
        ok(post(driver, "/api/v1/bookings/" + pending + "/accept", null));
        checkIn(driver, rider, pending);
        jdbc.update("UPDATE rides SET departure_time = now() WHERE ride_id = ?::uuid", rideId);
        ok(post(driver, "/api/v1/rides/" + rideId + "/start", null));
        ok(post(driver, "/api/v1/rides/" + rideId + "/complete", null));
        ok(post(admin, "/api/v1/admin/students/" + driver + "/remove", null));
        assertThat(code(post(rider, "/api/v1/bookings/" + pending + "/follow-up",
                Map.of("kind", "ITEM_LEFT_BEHIND", "message", "Keys")))).isEqualTo(409);
    }

    @Test
    void left_operatorSetupAndTheAdminLog() {
        when(supabaseAccounts.passwordIsCorrect(anyString(), anyString())).thenReturn(true);
        College college = ownCollege("setup.edu");
        String gone = newUserAt(college, "Hal", "8000000141");
        String first = newUserAt(college, "Ivy", "8000000142");
        String admins = "/api/v1/operator/colleges/" + college.getCollegeId() + "/admins";
        jdbc.update("UPDATE users SET removed_at = now() WHERE id = ?::uuid", gone);

        assertThat(code(post(OPERATOR, admins, Map.of("email", "hal@setup.edu")))).isEqualTo(409);
        assertThat(code(post(OPERATOR, admins, Map.of("email", "ivy@setup.edu")))).isEqualTo(201);

        String second = newUserAt(college, "Jon", "8000000143");
        ok(post(first, "/api/v1/admin/admins", Map.of("email", "jon@setup.edu", "owner", true)));
        ok(exchange(first, HttpMethod.DELETE, "/api/v1/account", Map.of("password", "x")));
        assertThat(ok(get(second, "/api/v1/admin/log?size=50")).toString()).contains("ADMIN_REMOVED");

        // A college moving domains keeps the old one for staff, in one correction.
        ok(exchange(OPERATOR, HttpMethod.PUT, "/api/v1/operator/colleges/" + college.getCollegeId(), Map.of(
                "name", "Setup", "emailDomain", "newsetup.edu", "campusLat", 12.9232, "campusLng", 77.50065,
                "staffEmailDomains", List.of("setup.edu"))));
    }

    @Test
    void fix_riderRecordOnlyCountsWhatWasTheRidersDoing() {
        College college = ownCollege("record.edu");
        String driver = newUserAt(college, "Ira", "8000000041");
        String rider = newUserAt(college, "Jai", "8000000042");
        String other = newUserAt(college, "Kala", "8000000043");
        giveCar(driver, "KA01AB0042");
        UUID riderId = UUID.fromString(rider);

        // Three days early is too early to start.
        String early = offer(driver, java.time.Duration.ofDays(3));
        assertThat(code(post(driver, "/api/v1/rides/" + early + "/start", null))).isEqualTo(409);

        // Giving up after the driver never showed.
        String missed = offer(driver, java.time.Duration.ofHours(5));
        String missedBooking = seat(driver, rider, missed);
        jdbc.update("UPDATE rides SET departure_time = now() - interval '1 hour' WHERE ride_id = ?::uuid", missed);
        jdbc.update("UPDATE bookings SET decided_at = now() - interval '2 days' WHERE booking_id = ?::uuid",
                missedBooking);
        ok(post(rider, "/api/v1/bookings/" + missedBooking + "/cancel", null));

        // Accepted when departure was already close.
        ok(post(rider, "/api/v1/bookings/" + seat(driver, rider, offer(driver, java.time.Duration.ofMinutes(50)))
                + "/cancel", null));
        assertThat(commuteRepository.countsFor(riderId, 3).getLateCancellations()).isZero();

        // Reporting a co-rider is not pulling out.
        String shared = offer(driver, java.time.Duration.ofHours(1));
        String mine = seat(driver, rider, shared);
        String theirs = seat(driver, other, shared);
        jdbc.update("UPDATE bookings SET decided_at = now() - interval '2 days' WHERE booking_id = ?::uuid", mine);
        ok(post(rider, "/api/v1/reports", Map.of("bookingId", theirs, "reason", "Harassed me")));
        assertThat(commuteRepository.countsFor(riderId, 3).getLateCancellations()).isZero();
    }

    @Test
    void fix_aDriverCanListTheirUpcomingRides() {
        College college = ownCollege("mine.edu");
        String driver = newUserAt(college, "Lata", "8000000051");
        String someoneElse = newUserAt(college, "Mani", "8000000052");
        giveCar(driver, "KA01AB0052");
        String second = offer(driver, java.time.Duration.ofHours(9));
        String first = offer(driver, java.time.Duration.ofHours(5));
        String cancelled = offer(driver, java.time.Duration.ofHours(7));
        ok(post(driver, "/api/v1/rides/" + cancelled + "/cancel", null));

        JsonNode mine = ok(get(driver, "/api/v1/rides/mine"));
        assertThat(mine.size()).isEqualTo(2);
        assertThat(mine.get(0).get("rideId").asText()).isEqualTo(first);
        assertThat(mine.get(1).get("rideId").asText()).isEqualTo(second);
        assertThat(ok(get(someoneElse, "/api/v1/rides/mine")).size()).isZero();
    }

    @Test
    void fix_deletingAnAccountScrubsItFromSosAlerts() {
        when(supabaseAccounts.passwordIsCorrect(anyString(), anyString())).thenReturn(true);
        College college = ownCollege("scrub.edu");
        String admin = ownerOf(college, "Nadmin", "8000000061");
        String driver = newUserAt(college, "Ojas", "8000000062");
        String rider = newUserAt(college, "Pallavi", "8000000063");
        giveCar(driver, "KA01AB0062");
        String rideId = offer(driver, java.time.Duration.ofMinutes(30));
        checkIn(driver, rider, seat(driver, rider, rideId));
        ok(post(driver, "/api/v1/rides/" + rideId + "/start", null));
        ok(post(rider, "/api/v1/rides/" + rideId + "/sos", null));
        eventuallyInbox(admin, "SOS_RAISED");
        ok(post(driver, "/api/v1/rides/" + rideId + "/complete", null));

        ok(exchange(rider, HttpMethod.DELETE, "/api/v1/account", Map.of("password", "x")));

        assertThat(ok(get(admin, "/api/v1/notifications?size=100")).toString())
                .contains("SOS_RAISED").doesNotContain("Pallavi", "8000000063");
    }

    @Test
    void fix_aRemovedStudentCanStillEraseTheirAccount() {
        when(supabaseAccounts.passwordIsCorrect(anyString(), anyString())).thenReturn(true);
        College college = ownCollege("erase.edu");
        String admin = ownerOf(college, "Qadmin", "8000000071");
        String grad = newUserAt(college, "Rhea", "8000000072");
        newUserAt(college, "Sam", "8000000073");
        ok(post(admin, "/api/v1/admin/students/remove", Map.of("emails", List.of("rhea@erase.edu"))));
        String path = "/api/v1/account/erase";

        // Only removed accounts: everyone else deletes from inside the app.
        assertThat(rest.postForEntity(path, Map.of("email", "sam@erase.edu", "password", "x"), JsonNode.class)
                .getStatusCode().value()).isEqualTo(400);
        assertThat(rest.postForEntity(path, Map.of("email", "rhea@erase.edu", "password", "x"), JsonNode.class)
                .getStatusCode().value()).isEqualTo(204);
        assertThat(jdbc.queryForObject("SELECT full_name FROM users WHERE id = ?::uuid", String.class, grad))
                .isEqualTo("Deleted user");

        // Erasing does not undo the removal.
        User again = new User();
        again.setCollege(college);
        again.setCollegeEmail("rhea@erase.edu");
        again.setPhoneNumber("8000000072");
        restrictionHolds.apply(again);
        assertThat(again.getRemovedAt()).isNotNull();
    }

    @Test
    void fix_staffDomainsAreTheOperatorsToGive() {
        College college = ownCollege("claims.edu");
        ownCollege("neighbour.edu");
        String admin = ownerOf(college, "Tadmin", "8000000081");
        Map<String, Object> settings = new HashMap<>(Map.of("campusGates", List.of(), "radiusMeters", 500,
                "staffEmailDomains", List.of("staff.claims.edu"), "fareCostPerKm", 8, "staffAllowed", true));

        assertThat(code(exchange(admin, HttpMethod.PUT, "/api/v1/admin/college/settings", settings))).isEqualTo(403);

        Map<String, Object> update = new HashMap<>(Map.of("name", "Claims", "emailDomain", "claims.edu",
                "campusLat", 12.9232, "campusLng", 77.50065,
                "staffEmailDomains", List.of("cse.neighbour.edu")));
        String path = "/api/v1/operator/colleges/" + college.getCollegeId();
        assertThat(code(exchange(OPERATOR, HttpMethod.PUT, path, update))).isEqualTo(409);
        update.put("staffEmailDomains", List.of("staff.claims.edu"));
        ok(exchange(OPERATOR, HttpMethod.PUT, path, update));
        // Keeping what the operator gave is allowed, and so is dropping it.
        ok(exchange(admin, HttpMethod.PUT, "/api/v1/admin/college/settings", settings));
        settings.put("staffEmailDomains", List.of());
        ok(exchange(admin, HttpMethod.PUT, "/api/v1/admin/college/settings", settings));
    }

    @Test
    void fix_endingALicenceCancelsTheRidesAfterIt() {
        College college = ownCollege("licence.edu");
        String driver = newUserAt(college, "Uma", "8000000091");
        String rider = newUserAt(college, "Vik", "8000000092");
        giveCar(driver, "KA01AB0092");
        String later = offer(driver, java.time.Duration.ofDays(10));
        String booking = seat(driver, rider, later);
        String sooner = offer(driver, java.time.Duration.ofMinutes(5));

        ok(exchange(OPERATOR, HttpMethod.PUT, "/api/v1/operator/colleges/" + college.getCollegeId() + "/licence",
                Map.of("endsOn", LocalDate.now(College.ZONE).plusDays(2).toString())));

        assertThat(status(rider, booking)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM rides WHERE ride_id = ?::uuid", String.class, later))
                .isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT status FROM rides WHERE ride_id = ?::uuid", String.class, sooner))
                .isEqualTo("SCHEDULED");
        eventuallyInbox(driver, "RIDE_CANCELLED");
    }

    /**
     * The route's own vertices up to the pickup, plus one fix about 150 m short of it. Vertices can
     * be further apart than the 500 m "approaching" radius, which would skip straight to "arrived".
     */
    static List<double[]> fixesUpToPickup(List<RoutePoint> route, int pickup) {
        List<double[]> fixes = new ArrayList<>();
        for (int i = 0; i < pickup; i++) {
            fixes.add(new double[]{route.get(i).lat(), route.get(i).lng()});
        }
        RoutePoint from = route.get(pickup - 1);
        RoutePoint to = route.get(pickup);
        double f = 1 - 150 / GeoMath.haversineMeters(from.lat(), from.lng(), to.lat(), to.lng());
        fixes.add(new double[]{from.lat() + f * (to.lat() - from.lat()), from.lng() + f * (to.lng() - from.lng())});
        fixes.add(new double[]{to.lat(), to.lng()});
        return fixes;
    }

    private College secondCollege() {
        College college = new College();
        college.setName("Second College");
        college.setEmailDomain("second.edu");
        return collegeRepository.save(college);
    }

    private College thirdCollege() {
        College college = new College();
        college.setName("Third College");
        college.setEmailDomain("managed.edu");
        college.setCampusLat(12.9232);
        college.setCampusLng(77.50065);
        return collegeRepository.save(college);
    }

    private String newUser(String name, String phone) {
        return newUserAt(collegeRepository.findByEmailDomain("rvce.edu.in").orElseThrow(), name, phone);
    }

    private String newUserAt(College college, String name, String phone) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFullName(name);
        user.setCollegeEmail(name.toLowerCase() + "@" + college.getEmailDomain());
        user.setPhoneNumber(phone);
        user.setCollege(college);
        userRepository.save(user);
        return user.getId().toString();
    }

    private List<String> ridesOf(String driverId) {
        return jdbc.queryForList("SELECT ride_id::text FROM rides WHERE driver_id = ?::uuid ORDER BY departure_time",
                String.class, driverId);
    }

    private void giveCar(String ownerId, String numberPlate) {
        giveVerifiedCar(ownerId, numberPlate);
    }

    private void giveVerifiedCar(String ownerId) {
        giveVerifiedCar(ownerId, "KA01AB1234");
    }

    private void giveVerifiedCar(String ownerId, String numberPlate) {
        Vehicle car = new Vehicle();
        car.setOwner(userRepository.findById(UUID.fromString(ownerId)).orElseThrow());
        car.setNumberPlate(numberPlate);
        car.setCarMake("Maruti");
        car.setCarModel("Swift");
        car.setNoOfSeats(4);
        car.setIsVerified(true);
        vehicleRepository.save(car);
    }

    private String bookAndAccept(String driver, String rider, String rideId, RoutePoint from, RoutePoint to) {
        Map<String, Object> request = new HashMap<>();
        request.put("seatsRequested", 1);
        request.put("pickup", Map.of("latitude", from.lat(), "longitude", from.lng()));
        request.put("drop", Map.of("latitude", to.lat(), "longitude", to.lng()));
        String bookingId = ok(post(rider, "/api/v1/rides/" + rideId + "/bookings", request)).get("bookingId").asText();
        ok(post(driver, "/api/v1/bookings/" + bookingId + "/accept", null));
        return bookingId;
    }

    private BlockingQueue<Map<?, ?>> listen(String userId) throws Exception {
        return listen(userId, "/user/queue/ride-progress");
    }

    private BlockingQueue<Map<?, ?>> listen(String userId, String destination) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new MappingJackson2MessageConverter());
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.add(HttpHeaders.AUTHORIZATION, "Bearer " + userId);
        StompSession session = client.connectAsync("ws://localhost:" + port + "/ws/tracking", headers,
                new StompSessionHandlerAdapter() {
                }).get(10, TimeUnit.SECONDS);

        BlockingQueue<Map<?, ?>> messages = new LinkedBlockingQueue<>();
        session.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders stompHeaders) {
                return Map.class;
            }

            @Override
            public void handleFrame(StompHeaders stompHeaders, Object payload) {
                messages.add((Map<?, ?>) payload);
            }
        });
        return messages;
    }

    private Map<String, Object> place(String name, double latitude, double longitude) {
        return Map.of("name", name, "address", name, "latitude", latitude, "longitude", longitude);
    }

    private String status(String caller, String bookingId) {
        return ok(get(caller, "/api/v1/bookings/" + bookingId)).get("status").asText();
    }

    private ResponseEntity<JsonNode> get(String userId, String path) {
        return exchange(userId, HttpMethod.GET, path, null);
    }

    private ResponseEntity<JsonNode> post(String userId, String path, Object body) {
        return exchange(userId, HttpMethod.POST, path, body);
    }

    private ResponseEntity<JsonNode> exchange(String userId, HttpMethod method, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(userId);
        return rest.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private JsonNode ok(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode().is2xxSuccessful())
                .as("%s %s", response.getStatusCode(), response.getBody())
                .isTrue();
        return response.getBody();
    }
}
