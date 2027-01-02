package com.linkride.backend.e2e;

import java.util.concurrent.locks.LockSupport;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import com.fasterxml.jackson.databind.JsonNode;
import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeRepository;
import com.linkride.backend.config.JwtService;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.repository.VehicleRepository;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * The calls the mobile app makes, with the field names its screens read. Supabase and Google are
 * stood in for by a small local web server; the database is a throwaway one.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "linkride.routing.provider=synthetic",
        "linkride.notifications.push-provider=logging",
        "linkride.devtools.enabled=false",
        "linkride.ratelimit.auth.capacity=1000",
        "SUPABASE_DB_PASSWORD=unused",
        "SUPABASE_JWT_SECRET=unused",
        "SUPABASE_PUBLISHABLE_KEY=unused",
        "GOOGLE_MAPS_API_KEY=unused",
        "MONGO_URI=mongodb://localhost:1/unused"
})
class AppApiTest {

    static final double CAMPUS_LAT = 12.9232;
    static final double CAMPUS_LNG = 77.50065;
    static final String KNOWN_LOGIN = "0b000000-0000-0000-0000-000000000001";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
            .withInitScript("e2e-baseline.sql");

    static final List<String> SAVED_PHOTOS = new CopyOnWriteArrayList<>();
    /** Photo files the server asked storage to remove. */
    static final List<String> REMOVED_PHOTOS = new CopyOnWriteArrayList<>();
    static final HttpServer OUTSIDE = outsideWorld();
    static final AtomicInteger PHONES = new AtomicInteger(9_200_000);

    @AfterAll
    static void closeOutsideWorld() {
        OUTSIDE.stop(0);
    }

    @DynamicPropertySource
    static void outside(DynamicPropertyRegistry registry) {
        String url = "http://localhost:" + OUTSIDE.getAddress().getPort();
        registry.add("SUPABASE_URL", () -> url);
        registry.add("supabase.service-role.key", () -> "service-test");
        registry.add("linkride.google-maps.geocode-base-url", () -> url + "/geocode");
        registry.add("linkride.geocode.photon-url", () -> url + "/photon");
    }

    @Autowired
    private TestRestTemplate rest;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CollegeRepository collegeRepository;
    @Autowired
    private VehicleRepository vehicleRepository;
    @MockitoBean
    private JwtService jwtService;

    /** A user's bearer token is simply their user id. */
    @BeforeEach
    void stubTokens() {
        when(jwtService.validateAndExtractClaims(anyString()))
                .thenAnswer(call -> Jwts.claims().subject(call.getArgument(0)).build());
        when(jwtService.extractUserId(anyString())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void renewsALogin() {
        if (!userRepository.existsById(UUID.fromString(KNOWN_LOGIN))) {
            save(UUID.fromString(KNOWN_LOGIN), "Renewer");
        }
        JsonNode auth = ok(send(null, HttpMethod.POST, "/api/v1/auth/refresh", Map.of("refreshToken", "good")));
        assertThat(auth.get("accessToken").asText()).isEqualTo("new-access");
        assertThat(auth.get("refreshToken").asText()).isEqualTo("new-refresh");
        assertThat(auth.get("user").get("fullName").asText()).isEqualTo("Renewer");

        assertThat(send(null, HttpMethod.POST, "/api/v1/auth/refresh", Map.of("refreshToken", "bad"))
                .getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void saysWhenAnEmailIsNotConfirmed_andSendsItAgain() {
        ResponseEntity<JsonNode> login = send(null, HttpMethod.POST, "/api/v1/auth/login",
                Map.of("email", "new@rvce.edu.in", "password", "unconfirmed"));
        assertThat(login.getBody().get("code").asText()).isEqualTo("EMAIL_NOT_CONFIRMED");

        assertThat(send(null, HttpMethod.POST, "/api/v1/auth/resend-confirmation",
                Map.of("email", "new@rvce.edu.in")).getStatusCode().value()).isEqualTo(204);
    }

    @Test
    void tellsSomeoneWhoAlreadyHasAnAccountToLogIn() {
        ResponseEntity<JsonNode> signup = send(null, HttpMethod.POST, "/api/v1/auth/signup", Map.of(
                "name", "Again", "phone", "9876543210", "email", "again@rvce.edu.in",
                "password", "password1", "confirmPassword", "password1", "acceptedTermsVersion", "1"));
        assertThat(signup.getStatusCode().value()).isEqualTo(409);
        assertThat(signup.getBody().get("message").asText()).isEqualTo("You already have an account. Log in instead.");
    }

    @Test
    void describesTheCollegeBeforeAnyoneLogsIn() {
        JsonNode college = ok(send(null, HttpMethod.GET, "/api/v1/college", null));
        assertThat(college.get("name").asText()).isEqualTo("RV College of Engineering");
        assertThat(college.get("emailDomain").asText()).isEqualTo("rvce.edu.in");
        assertThat(college.get("campus").get("latitude").asDouble()).isEqualTo(CAMPUS_LAT);
        assertThat(college.get("campus").get("name").asText()).isNotBlank();
        assertThat(college.get("campus").get("address").asText()).isNotBlank();
        assertThat(college.get("riderCostPerKm").asDouble()).isEqualTo(4.0);
    }

    @Test
    void showsAndChangesMyProfile() {
        String me = newUser("Profile");
        JsonNode profile = ok(send(me, HttpMethod.GET, "/api/v1/users/me", null));
        assertThat(profile.get("fullName").asText()).isEqualTo("Profile");
        assertThat(profile.get("ridesShared").asInt()).isZero();
        assertThat(profile.get("saved").asInt()).isZero();
        assertThat(profile.get("paused").asBoolean()).isFalse();
        assertThat(profile.get("rating").isNull()).isTrue();

        String phone = nextPhone();
        JsonNode changed = ok(send(me, HttpMethod.PATCH, "/api/v1/users/me",
                Map.of("fullName", "New Name", "phoneNumber", phone, "gender", "Female")));
        assertThat(changed.get("fullName").asText()).isEqualTo("New Name");
        assertThat(changed.get("phoneNumber").asText()).isEqualTo(phone);
        assertThat(changed.get("gender").asText()).isEqualTo("Female");

        assertThat(send(me, HttpMethod.PATCH, "/api/v1/users/me",
                Map.of("fullName", "New Name", "phoneNumber", phone, "gender", "Male"))
                .getStatusCode().value()).isEqualTo(409);
    }

    @Test
    void savesADriversUpiId() {
        String me = newUser("Upi");
        Map<String, Object> update = new HashMap<>(Map.of("fullName", "Upi", "phoneNumber", nextPhone()));

        update.put("upiId", "chirag@okbank");
        assertThat(ok(send(me, HttpMethod.PATCH, "/api/v1/users/me", update)).get("upiId").asText())
                .isEqualTo("chirag@okbank");

        update.put("upiId", "not-a-upi");
        assertThat(send(me, HttpMethod.PATCH, "/api/v1/users/me", update).getStatusCode().value()).isEqualTo(400);

        update.remove("upiId");
        ok(send(me, HttpMethod.PATCH, "/api/v1/users/me", update));
        assertThat(ok(send(me, HttpMethod.GET, "/api/v1/users/me", null)).get("upiId").asText())
                .isEqualTo("chirag@okbank");

        update.put("upiId", "");
        assertThat(ok(send(me, HttpMethod.PATCH, "/api/v1/users/me", update)).get("upiId").isNull()).isTrue();
    }

    @Test
    void aBlockedStudentIsToldTheAccountIsPaused() {
        String me = newUser("Blocked");
        jdbc.update("UPDATE users SET blocked = true WHERE id = ?::uuid", me);

        assertThat(ok(send(me, HttpMethod.GET, "/api/v1/users/me", null)).get("paused").asBoolean()).isTrue();
        ResponseEntity<JsonNode> search = send(me, HttpMethod.POST, "/api/v1/rides/search",
                searchBody(OffsetDateTime.now().plusHours(1), 30));
        assertThat(search.getStatusCode().value()).isEqualTo(403);
        assertThat(search.getBody().get("code").asText()).isEqualTo("ACCOUNT_PAUSED");
        // The "account paused" screen still lets them write to the admin.
        ok(send(me, HttpMethod.POST, "/api/v1/reports",
                Map.of("reason", "ACCOUNT_HELP", "details", "Why?")));
    }

    @Test
    void listsAndResendsMyCar() {
        String me = newUser("Owner");
        String plate = "KA05" + nextPhone().substring(6);
        Map<String, Object> car = new HashMap<>(Map.of("numberPlate", plate, "carMake", "Maruti",
                "carModel", "Dzire", "colour", "White", "noOfSeats", 3, "hasAc", true));
        String carId = ok(send(me, HttpMethod.POST, "/api/v1/vehicles", car)).get("carId").asText();

        JsonNode mine = ok(send(me, HttpMethod.GET, "/api/v1/vehicles/mine", null));
        assertThat(mine.get(0).get("reviewStatus").asText()).isEqualTo("PENDING");

        jdbc.update("UPDATE vehicles SET rejection_reason = 'Wrong plate' WHERE car_id = ?::uuid", carId);
        JsonNode rejected = ok(send(me, HttpMethod.GET, "/api/v1/vehicles/mine", null)).get(0);
        assertThat(rejected.get("reviewStatus").asText()).isEqualTo("REJECTED");
        assertThat(rejected.get("rejectionReason").asText()).isEqualTo("Wrong plate");

        car.put("colour", "Blue");
        JsonNode resent = ok(send(me, HttpMethod.PUT, "/api/v1/vehicles/" + carId, car));
        assertThat(resent.get("colour").asText()).isEqualTo("Blue");
        assertThat(resent.get("reviewStatus").asText()).isEqualTo("PENDING");

        assertThat(send(newUser("Stranger"), HttpMethod.PUT, "/api/v1/vehicles/" + carId, car)
                .getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void findsAddressesAndNamesAPoint() {
        String me = newUser("Searcher");
        JsonNode places = ok(send(me, HttpMethod.GET, "/api/v1/geocode?query=nagar", null));
        assertThat(places.get(0).get("name").asText()).isEqualTo("RR Nagar Arch");
        assertThat(places.get(0).get("address").asText()).isEqualTo("RR Nagar Arch, Bengaluru");
        assertThat(places.get(0).get("latitude").asDouble()).isEqualTo(12.97);
        assertThat(places.get(0).get("longitude").asDouble()).isEqualTo(77.51);

        assertThat(ok(send(me, HttpMethod.GET, "/api/v1/geocode?lat=12.97&lng=77.51", null)).get(0)
                .get("name").asText()).isEqualTo("RR Nagar Arch");

        // Google answers when OpenStreetMap finds nothing.
        assertThat(ok(send(me, HttpMethod.GET, "/api/v1/geocode?query=google-only", null)).get(0)
                .get("name").asText()).isEqualTo("Nagarbhavi Circle");
    }

    @Test
    void refusesARideAwayFromCampusByName() {
        String driver = newUser("OffCampus");
        verifiedCar(driver);
        ResponseEntity<JsonNode> ride = send(driver, HttpMethod.POST, "/api/v1/rides", Map.of(
                "pickup", place("A", 13.05, 77.60), "destination", place("B", 13.10, 77.65),
                "departureTime", OffsetDateTime.now().plusHours(1).toString(), "offeredSeats", 2));
        assertThat(ride.getStatusCode().value()).isEqualTo(400);
        assertThat(ride.getBody().get("code").asText()).isEqualTo("RIDE_OFF_CAMPUS");
    }

    @Test
    void aRideFromSearchToRating() {
        String driver = newUser("Priya");
        String rider = newUser("Chirag");
        verifiedCar(driver);
        OffsetDateTime departure = OffsetDateTime.now().plusHours(5);
        String rideId = ok(send(driver, HttpMethod.POST, "/api/v1/rides", Map.of(
                "pickup", place("Start", CAMPUS_LAT, 77.4652),
                "destination", place("Campus", CAMPUS_LAT, CAMPUS_LNG),
                "departureTime", departure.toString(), "offeredSeats", 3))).get("rideId").asText();

        // Five hours away is outside the usual half hour, and inside the half day the home screen asks for.
        assertThat(ok(send(rider, HttpMethod.POST, "/api/v1/rides/search",
                searchBody(OffsetDateTime.now().plusMinutes(30), 30))).get("matches").size()).isZero();
        JsonNode match = ok(send(rider, HttpMethod.POST, "/api/v1/rides/search",
                searchBody(OffsetDateTime.now().plusMinutes(30), 720))).get("matches").get(0);
        assertThat(match.get("rideId").asText()).isEqualTo(rideId);
        assertThat(match.get("driverName").asText()).isEqualTo("Priya");
        assertThat(match.get("driverRating").isNull()).isTrue();
        assertThat(match.get("vehicle").get("carModel").asText()).isEqualTo("Swift");
        // Riders see the car, never the owner's email.
        assertThat(match.get("vehicle").has("ownerEmail")).isFalse();
        assertThat(match.get("originName").asText()).isEqualTo("Start");
        assertThat(match.get("destinationName").asText()).isEqualTo("Campus");
        assertThat(match.get("availableSeats").asInt()).isEqualTo(3);
        assertThat(match.get("walkToPickupMeters").isInt()).isTrue();
        assertThat(match.get("walkFromDropMeters").isInt()).isTrue();
        assertThat(match.get("fareEstimate").asInt()).isPositive();
        assertThat(OffsetDateTime.parse(match.get("departureTime").asText())).isNotNull();
        assertThat(OffsetDateTime.parse(match.get("dropTime").asText()))
                .isAfter(OffsetDateTime.parse(match.get("pickupTime").asText()));

        JsonNode asked = ok(send(rider, HttpMethod.POST, "/api/v1/rides/" + rideId + "/bookings", Map.of(
                "seatsRequested", 1, "pickup", match.get("pickup"), "drop", match.get("drop"),
                "pickupLabel", "Gate", "dropLabel", "Campus")));
        String booking = "/api/v1/bookings/" + asked.get("bookingId").asText();

        JsonNode received = ok(send(driver, HttpMethod.GET, "/api/v1/bookings/received", null)).get(0);
        assertThat(received.get("passengerName").asText()).isEqualTo("Chirag");
        assertThat(received.get("riderRecord").get("noShows").asInt()).isZero();
        assertThat(received.get("pickupOffRouteMeters").isInt()).isTrue();
        assertThat(OffsetDateTime.parse(received.get("pickupTime").asText())).isAfter(OffsetDateTime.now());
        JsonNode ride = received.get("ride");
        assertThat(ride.get("pickup").get("name").asText()).isEqualTo("Start");
        assertThat(ride.get("destination").get("name").asText()).isEqualTo("Campus");
        assertThat(ride.get("vehicle").get("numberPlate").asText()).isNotBlank();
        assertThat(ride.get("routePolyline").asText()).isNotBlank();
        assertThat(ride.get("estimatedDurationSeconds").asInt()).isPositive();

        // Nothing to pay or rate before the ride has happened.
        assertThat(send(rider, HttpMethod.POST, booking + "/paid", null).getStatusCode().value()).isEqualTo(409);
        assertThat(send(rider, HttpMethod.POST, booking + "/rating", Map.of("stars", 5))
                .getStatusCode().value()).isEqualTo(409);

        // Accepting draws the road through the stop, and the test router draws a new one each time, so the
        // price that holds is the one agreed here.
        int agreedFare = ok(send(driver, HttpMethod.POST, booking + "/accept", null)).get("fareEstimate").asInt();
        jdbc.update("UPDATE users SET upi_id = 'driver@okbank' WHERE id = ?::uuid", driver);
        // A UPI ID goes back to its owner only.
        assertThat(ok(send(rider, HttpMethod.GET, booking, null)).toString())
                .doesNotContain("upiId", "driver@okbank");
        String code = ok(send(driver, HttpMethod.POST, booking + "/boarding/qr", null)).get("token").asText();
        ok(send(rider, HttpMethod.POST, "/api/v1/boarding/check-in", Map.of("token", code)));
        // A ride can only be started close to its departure, so bring this one forward.
        jdbc.update("UPDATE rides SET departure_time = now() + interval '10 minutes' WHERE ride_id = ?::uuid",
                rideId);
        ok(send(driver, HttpMethod.POST, "/api/v1/rides/" + rideId + "/start", null));
        ok(send(driver, HttpMethod.POST, "/api/v1/rides/" + rideId + "/complete", null));

        assertThat(send(driver, HttpMethod.POST, booking + "/paid", null).getStatusCode().value()).isEqualTo(403);
        assertThat(send(driver, HttpMethod.POST, booking + "/payment-not-received", null)
                .getStatusCode().value()).isEqualTo(409);
        assertThat(send(rider, HttpMethod.POST, booking + "/paid", Map.of("method", "UPI", "reference", "123"))
                .getStatusCode().value()).isEqualTo(400);
        JsonNode claim = ok(send(rider, HttpMethod.POST, booking + "/paid",
                Map.of("method", "UPI", "reference", "123456789012")));
        assertThat(claim.get("riderPaidAt").isNull()).isFalse();
        assertThat(claim.get("paymentMethod").asText()).isEqualTo("UPI");
        assertThat(claim.get("paymentReference").asText()).isEqualTo("123456789012");
        assertThat(claim.get("paidAmount").asInt()).isEqualTo(claim.get("fareEstimate").asInt()).isPositive();

        assertThat(send(rider, HttpMethod.POST, booking + "/payment-not-received", null)
                .getStatusCode().value()).isEqualTo(403);
        assertThat(ok(send(driver, HttpMethod.POST, booking + "/payment-not-received", null))
                .get("paymentDisputedAt").isNull()).isFalse();
        // An older app sends no body; claiming again still clears the dispute and keeps what was recorded.
        JsonNode again = ok(send(rider, HttpMethod.POST, booking + "/paid", null));
        assertThat(again.get("paymentDisputedAt").isNull()).isTrue();
        assertThat(again.get("paymentMethod").asText()).isEqualTo("UPI");
        assertThat(send(rider, HttpMethod.POST, booking + "/payment-received", null)
                .getStatusCode().value()).isEqualTo(403);
        assertThat(ok(send(driver, HttpMethod.POST, booking + "/payment-received", null))
                .get("paymentReceivedAt").isNull()).isFalse();
        assertThat(send(driver, HttpMethod.POST, booking + "/payment-not-received", null)
                .getStatusCode().value()).isEqualTo(409);

        assertThat(send(rider, HttpMethod.POST, booking + "/rating", Map.of("stars", 9))
                .getStatusCode().value()).isEqualTo(400);
        ok(send(rider, HttpMethod.POST, booking + "/rating",
                Map.of("stars", 4, "tags", new String[]{"On time"})));
        assertThat(send(rider, HttpMethod.POST, booking + "/rating", Map.of("stars", 1))
                .getStatusCode().value()).isEqualTo(409);
        ok(send(driver, HttpMethod.POST, booking + "/rating", Map.of("stars", 5)));

        // Each side sees the rating they gave, and only their own.
        assertThat(ok(send(rider, HttpMethod.GET, booking, null)).get("myRating").get("stars").asInt()).isEqualTo(4);
        assertThat(ok(send(rider, HttpMethod.GET, "/api/v1/bookings/mine", null)).get(0)
                .get("myRating").get("tags").get(0).asText()).isEqualTo("On time");
        assertThat(ok(send(driver, HttpMethod.GET, booking, null)).get("myRating").get("stars").asInt()).isEqualTo(5);

        JsonNode driverProfile = ok(send(driver, HttpMethod.GET, "/api/v1/users/me", null));
        assertThat(driverProfile.get("rating").asDouble()).isEqualTo(4.0);
        assertThat(driverProfile.get("ridesShared").asInt()).isEqualTo(1);
        assertThat(driverProfile.get("saved").asInt()).isEqualTo(agreedFare);
        assertThat(ok(send(rider, HttpMethod.GET, booking, null)).get("ride").get("driverRating").asDouble())
                .isEqualTo(4.0);
        assertThat(ok(send(driver, HttpMethod.GET, booking, null)).get("passengerRating").asDouble())
                .isEqualTo(5.0);

        ok(send(rider, HttpMethod.POST, "/api/v1/reports", Map.of(
                "bookingId", asked.get("bookingId").asText(), "reason", "RUDE", "details", "Shouted")));
        assertThat(jdbc.queryForObject("SELECT reason FROM reports WHERE booking_id = ?::uuid", String.class,
                asked.get("bookingId").asText())).isEqualTo("Rude or harassing: Shouted");
    }

    @Test
    void takesAMessageForTheAdminWithoutABooking() {
        String me = newUser("Writer");
        String admin = newUser("Warden");
        jdbc.update("INSERT INTO college_admins (user_id, college_id, is_owner) "
                + "SELECT id, college_id, true FROM users WHERE id = ?::uuid", admin);

        ok(send(me, HttpMethod.POST, "/api/v1/reports",
                Map.of("reason", "ACCOUNT_HELP", "details", "Why am I paused?")));

        // The notification is written in the background, after the report is saved.
        JsonNode inbox = ok(send(admin, HttpMethod.GET, "/api/v1/notifications", null)).get("content");
        for (int tries = 0; inbox.isEmpty() && tries < 50; tries++) {
            LockSupport.parkNanos(100_000_000);
            inbox = ok(send(admin, HttpMethod.GET, "/api/v1/notifications", null)).get("content");
        }
        assertThat(inbox.toString()).contains("Writer", "Why am I paused?");
        assertThat(send(me, HttpMethod.POST, "/api/v1/reports", Map.of("reason", "ACCOUNT_HELP"))
                .getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void letsTheAdminWebsiteCallFromABrowser_andNoOtherSite() throws Exception {
        assertThat(preflight("http://localhost:5173").headers().firstValue("Access-Control-Allow-Origin"))
                .contains("http://localhost:5173");

        HttpResponse<Void> stranger = preflight("https://somewhere-else.example");
        assertThat(stranger.statusCode()).isEqualTo(403);
        assertThat(stranger.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    @Test
    void showsAnAdminWhoOwnsACar_andHowTheReportedStudentStands() {
        String driver = newUser("Reported");
        String rider = newUser("Reporter");
        String admin = newUser("Checker");
        makeAdmin(admin);
        verifiedCar(driver);
        jdbc.update("UPDATE vehicles SET is_verified = false WHERE owner_id = ?::uuid", driver);

        JsonNode waiting = ok(send(admin, HttpMethod.GET, "/api/v1/admin/vehicles", null));
        assertThat(waiting.findValuesAsText("ownerEmail")).contains("reported@rvce.edu.in");

        String carId = "";
        for (JsonNode car : waiting) {
            if (car.get("ownerId").asText().equals(driver)) {
                carId = car.get("carId").asText();
            }
        }
        ok(send(admin, HttpMethod.POST, "/api/v1/admin/vehicles/" + carId + "/approve", null));
        String rideId = ok(send(driver, HttpMethod.POST, "/api/v1/rides", Map.of(
                "pickup", place("Start", CAMPUS_LAT, 77.4652),
                "destination", place("Campus", CAMPUS_LAT, CAMPUS_LNG),
                "departureTime", OffsetDateTime.now().plusHours(2).toString(), "offeredSeats", 2)))
                .get("rideId").asText();
        String bookingId = ok(send(rider, HttpMethod.POST, "/api/v1/rides/" + rideId + "/bookings", Map.of(
                "seatsRequested", 1, "pickup", place("Gate", CAMPUS_LAT, 77.4700),
                "drop", place("Campus", CAMPUS_LAT, CAMPUS_LNG)))).get("bookingId").asText();
        ok(send(rider, HttpMethod.POST, "/api/v1/reports",
                Map.of("bookingId", bookingId, "reason", "RUDE", "details", "Shouted")));

        String report = "";
        for (JsonNode each : ok(send(admin, HttpMethod.GET, "/api/v1/admin/reports", null))) {
            if (each.get("reportedId").asText().equals(driver)) {
                report = "/api/v1/admin/reports/" + each.get("reportId").asText();
            }
        }
        assertThat(ok(send(admin, HttpMethod.GET, report, null)).get("reportedStatus").asText())
                .isEqualTo("ACTIVE");

        ok(send(admin, HttpMethod.POST, "/api/v1/admin/students/" + driver + "/suspend",
                Map.of("until", OffsetDateTime.now().plusDays(7).toString())));
        JsonNode suspended = ok(send(admin, HttpMethod.GET, report, null));
        assertThat(suspended.get("reportedStatus").asText()).isEqualTo("SUSPENDED");
        assertThat(suspended.get("reportedSuspendedUntil").isNull()).isFalse();
    }

    private HttpResponse<Void> preflight(String origin) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(rest.getRootUri() + "/api/v1/admin/stats"))
                .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "authorization")
                .build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding());
    }

    private void makeAdmin(String userId) {
        jdbc.update("INSERT INTO college_admins (user_id, college_id, is_owner) "
                + "SELECT id, college_id, true FROM users WHERE id = ?::uuid", userId);
    }

    private Map<String, Object> searchBody(OffsetDateTime time, int tolerance) {
        return Map.of("origin", place("Home", CAMPUS_LAT, 77.4700),
                "destination", place("Campus", CAMPUS_LAT, CAMPUS_LNG),
                "desiredDepartureTime", time.toString(), "passengerCount", 1,
                "timeToleranceMinutes", tolerance);
    }

    private static Map<String, Object> place(String name, double latitude, double longitude) {
        return Map.of("name", name, "address", name, "latitude", latitude, "longitude", longitude);
    }

    private static String nextPhone() {
        return "910" + PHONES.incrementAndGet();
    }

    @Test
    void showsAPhotoOnlyToThePeopleSharingARide() throws IOException {
        String rider = newUser("Faceowner");
        String driver = newUser("Facedriver");
        String stranger = newUser("Onlooker");
        String photo = "/api/v1/users/" + rider + "/photo";

        String first = ok(upload(rider, png())).get("url").asText();
        String url = ok(upload(rider, png())).get("url").asText();
        assertThat(url).contains("/storage/v1/object/sign/profile-photos/" + rider + "/").isNotEqualTo(first);
        assertThat(REMOVED_PHOTOS).anyMatch(removed -> first.contains(removed));

        assertThat(ok(send(rider, HttpMethod.GET, photo, null)).get("url").asText()).isEqualTo(url);
        assertThat(status(stranger, photo)).isEqualTo(404);
        assertThat(status(driver, photo)).isEqualTo(404);

        verifiedCar(driver);
        String rideId = ok(send(driver, HttpMethod.POST, "/api/v1/rides", Map.of(
                "pickup", place("Start", CAMPUS_LAT, 77.4652),
                "destination", place("Campus", CAMPUS_LAT, CAMPUS_LNG),
                "departureTime", OffsetDateTime.now().plusHours(2).toString(), "offeredSeats", 2)))
                .get("rideId").asText();
        ok(send(rider, HttpMethod.POST, "/api/v1/rides/" + rideId + "/bookings", Map.of(
                "seatsRequested", 1, "pickup", place("Gate", CAMPUS_LAT, 77.4700),
                "drop", place("Campus", CAMPUS_LAT, CAMPUS_LNG))));
        UUID ride = UUID.fromString(rideId);

        for (String open : List.of("PENDING", "ACCEPTED", "CHECKED_IN")) {
            jdbc.update("UPDATE bookings SET status = ? WHERE ride_id = ?", open, ride);
            assertThat(status(driver, photo)).as(open).isEqualTo(200);
        }
        jdbc.update("UPDATE bookings SET status = 'REJECTED' WHERE ride_id = ?", ride);
        assertThat(status(driver, photo)).isEqualTo(404);
        jdbc.update("UPDATE bookings SET status = 'COMPLETED' WHERE ride_id = ?", ride);
        jdbc.update("UPDATE rides SET status = 'COMPLETED', ended_at = now() - interval '23 hours' "
                + "WHERE ride_id = ?", ride);
        assertThat(status(driver, photo)).isEqualTo(200);
        jdbc.update("UPDATE rides SET ended_at = now() - interval '25 hours' WHERE ride_id = ?", ride);
        assertThat(status(driver, photo)).isEqualTo(404);

        assertThat(send(rider, HttpMethod.DELETE, "/api/v1/account/photo", null).getStatusCode().value())
                .isEqualTo(204);
        assertThat(REMOVED_PHOTOS).anyMatch(removed -> url.contains(removed));
        assertThat(status(rider, photo)).isEqualTo(404);

        ResponseEntity<JsonNode> big = upload(rider, new byte[3 * 1024 * 1024]);
        assertThat(big.getStatusCode().value()).isEqualTo(400);
        assertThat(big.getBody().get("message").asText()).isEqualTo("That photo is larger than 2 MB");
    }

    @Test
    void letsOnlyTheirOwnCollegesAdminSeeAndRemoveAPhoto() throws IOException {
        String student = newUser("Pictured");
        String admin = newUser("Photoadmin");
        jdbc.update("INSERT INTO college_admins (user_id, college_id, is_owner) "
                + "SELECT id, college_id, true FROM users WHERE id = ?::uuid", admin);
        String url = ok(upload(student, png())).get("url").asText();
        String path = "/api/v1/admin/students/" + student + "/photo";

        assertThat(status(student, path)).isEqualTo(403);
        assertThat(ok(send(admin, HttpMethod.GET, path, null)).get("url").asText()).isEqualTo(url);
        assertThat(status(admin, "/api/v1/admin/students/" + UUID.randomUUID() + "/photo")).isEqualTo(404);
        assertThat(send(admin, HttpMethod.DELETE, path, null).getStatusCode().value()).isEqualTo(204);

        assertThat(REMOVED_PHOTOS).anyMatch(removed -> url.contains(removed));
        UUID elsewhere = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, full_name, college_email, phone_number) VALUES (?, 'Elsewhere', "
                + "'elsewhere@other.edu', ?)", elsewhere, nextPhone());
        assertThat(status(admin, "/api/v1/admin/students/" + elsewhere + "/photo")).isEqualTo(404);
        assertThat(send(student, HttpMethod.PUT, "/api/v1/account/photo", Map.of()).getStatusCode().value())
                .isEqualTo(400);
        assertThat(status(student, "/api/v1/users/" + student + "/photo")).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT action FROM admin_actions WHERE target_id = ?::uuid", String.class,
                student)).isEqualTo("STUDENT_PHOTO_REMOVED");
    }

    private static byte[] png() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    private ResponseEntity<JsonNode> upload(String userId, byte[] picture) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new ByteArrayResource(picture) {
            @Override
            public String getFilename() {
                return "me.png";
            }
        });
        return send(userId, HttpMethod.PUT, "/api/v1/account/photo", body);
    }

    private int status(String userId, String path) {
        return send(userId, HttpMethod.GET, path, null).getStatusCode().value();
    }

    private String newUser(String name) {
        return save(UUID.randomUUID(), name);
    }

    private String save(UUID id, String name) {
        College college = collegeRepository.findByEmailDomain("rvce.edu.in").orElseThrow();
        User user = new User();
        user.setId(id);
        user.setFullName(name);
        user.setCollegeEmail(name.toLowerCase() + "@" + college.getEmailDomain());
        user.setPhoneNumber(nextPhone());
        user.setCollege(college);
        userRepository.save(user);
        return id.toString();
    }

    private void verifiedCar(String ownerId) {
        Vehicle car = new Vehicle();
        car.setOwner(userRepository.findById(UUID.fromString(ownerId)).orElseThrow());
        car.setNumberPlate("KA09" + nextPhone().substring(6));
        car.setCarMake("Maruti");
        car.setCarModel("Swift");
        car.setNoOfSeats(4);
        car.setIsVerified(true);
        vehicleRepository.save(car);
    }

    private ResponseEntity<JsonNode> send(String userId, HttpMethod method, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        if (userId != null) {
            headers.setBearerAuth(userId);
        }
        return rest.exchange(path, method, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private static JsonNode ok(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode().is2xxSuccessful())
                .as("%s %s", response.getStatusCode(), response.getBody())
                .isTrue();
        return response.getBody();
    }

    private static HttpServer outsideWorld() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                String path = exchange.getRequestURI().toString();
                String sent = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                int status = 200;
                String reply = "{}";
                if (path.startsWith("/storage/v1/object/list/")) {
                    String folder = sent.replaceAll(".*\"prefix\":\"([^\"]*)\".*", "$1") + "/";
                    reply = SAVED_PHOTOS.stream()
                            .filter(saved -> saved.startsWith(folder) && !REMOVED_PHOTOS.contains(saved))
                            .map(saved -> "{\"name\":\"" + saved.substring(folder.length()) + "\"}")
                            .collect(java.util.stream.Collectors.joining(",", "[", "]"));
                } else if (path.startsWith("/auth/v1/token?grant_type=refresh_token")) {
                    if (sent.contains("\"good\"")) {
                        reply = "{\"access_token\":\"new-access\",\"refresh_token\":\"new-refresh\","
                                + "\"expires_in\":3600,\"user\":{\"id\":\"" + KNOWN_LOGIN + "\"}}";
                    } else {
                        status = 400;
                        reply = "{\"error_code\":\"refresh_token_not_found\"}";
                    }
                } else if (path.startsWith("/auth/v1/token?grant_type=password")) {
                    status = 400;
                    reply = "{\"error_code\":\"email_not_confirmed\"}";
                } else if (path.startsWith("/auth/v1/signup")) {
                    status = 422;
                    reply = "{\"error_code\":\"user_already_exists\",\"msg\":\"User already registered\"}";
                } else if (path.startsWith("/storage/v1/object/sign/")) {
                    reply = "{\"signedURL\":\"" + path.substring("/storage/v1".length()) + "?token=t\"}";
                } else if (path.startsWith("/storage/v1/object/") && exchange.getRequestMethod().equals("DELETE")) {
                    REMOVED_PHOTOS.add(path.substring("/storage/v1/object/profile-photos/".length()));
                } else if (path.startsWith("/storage/v1/object/profile-photos/")) {
                    SAVED_PHOTOS.add(path.substring("/storage/v1/object/profile-photos/".length()));
                } else if (path.startsWith("/photon/")) {
                    // "google-only" stands for a place OpenStreetMap does not have.
                    reply = path.contains("google-only") ? "{\"features\":[]}"
                            : "{\"features\":[{\"geometry\":{\"coordinates\":[77.51,12.97]},"
                            + "\"properties\":{\"name\":\"RR Nagar Arch\",\"city\":\"Bengaluru\"}}]}";
                } else if (path.startsWith("/geocode")) {
                    reply = "{\"status\":\"OK\",\"results\":[{\"formatted_address\":"
                            + "\"Nagarbhavi Circle, Bengaluru, Karnataka\","
                            + "\"geometry\":{\"location\":{\"lat\":12.96,\"lng\":77.5}}}]}";
                }
                byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
