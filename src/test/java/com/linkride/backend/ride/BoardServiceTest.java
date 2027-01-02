package com.linkride.backend.ride;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.CampusRule;
import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeRepository;
import com.linkride.backend.college.Direction;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.location.GeoPoint;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.safety.Report;
import com.linkride.backend.safety.ReportRepository;
import com.linkride.backend.safety.ReportStatus;
import com.linkride.backend.repository.VehicleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/** The board's filters are its query, so they are checked against a real database. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {"spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"})
@Testcontainers(disabledWithoutDocker = true)
@Import({BoardService.class, CampusRule.class})
class BoardServiceTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    private static final AtomicLong PHONE = new AtomicLong(9_100_000_000L);
    private static final double CAMPUS_LAT = 12.9232;
    private static final double CAMPUS_LNG = 77.50065;

    @Autowired
    private BoardService boardService;
    @Autowired
    private RideRepository rideRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private VehicleRepository vehicleRepository;
    @Autowired
    private CollegeRepository collegeRepository;
    @Autowired
    private ReportRepository reportRepository;

    @Autowired
    private BookingRepository bookingRepository;

    private College college;
    private User viewer;

    @BeforeEach
    void setUp() {
        college = newCollege();
        viewer = newStudent(college);
    }

    @Test
    void emptyBoard_isAnEmptyList() {
        assertThat(boardService.board(viewer.getId(), Direction.TO_CAMPUS)).isEmpty();
    }

    @Test
    void showsOnlyTheRequestedDirection() {
        Ride to = ride(newStudent(college), Direction.TO_CAMPUS, 2);
        Ride from = ride(newStudent(college), Direction.FROM_CAMPUS, 2);

        assertThat(ids(Direction.TO_CAMPUS)).containsExactly(to.getRideId());
        assertThat(ids(Direction.FROM_CAMPUS)).containsExactly(from.getRideId());
    }

    @Test
    void listsSoonestFirstWithTheDriversName() {
        Ride later = ride(newStudent(college), Direction.TO_CAMPUS, 5);
        Ride sooner = ride(newStudent(college), Direction.TO_CAMPUS, 1);

        assertThat(ids(Direction.TO_CAMPUS)).containsExactly(sooner.getRideId(), later.getRideId());
        assertThat(boardService.board(viewer.getId(), Direction.TO_CAMPUS).get(0).driverName()).isEqualTo("Student");
    }

    @Test
    void leavesOutAnotherCollegesRides() {
        ride(newStudent(newCollege()), Direction.TO_CAMPUS, 2);

        assertThat(ids(Direction.TO_CAMPUS)).isEmpty();
    }

    @Test
    void leavesOutTheViewersOwnRides() {
        ride(viewer, Direction.TO_CAMPUS, 2);

        assertThat(ids(Direction.TO_CAMPUS)).isEmpty();
    }

    @Test
    void leavesOutRidesThatAreDepartedFullOrNotScheduled() {
        ride(newStudent(college), Direction.TO_CAMPUS, -1);
        Ride full = ride(newStudent(college), Direction.TO_CAMPUS, 2);
        full.setAvailableSeats(0);
        rideRepository.save(full);
        Ride cancelled = ride(newStudent(college), Direction.TO_CAMPUS, 2);
        cancelled.setStatus(RideStatus.CANCELLED);
        rideRepository.save(cancelled);

        assertThat(ids(Direction.TO_CAMPUS)).isEmpty();
    }

    @Test
    void showsAtMostFifty() {
        User driver = newStudent(college);
        for (int i = 1; i <= 51; i++) {
            ride(driver, Direction.TO_CAMPUS, i);
        }

        assertThat(ids(Direction.TO_CAMPUS)).hasSize(50);
    }

    @Test
    void leavesOutReportedPairsBothWaysAndRestrictedDrivers() {
        User iReported = newStudent(college);
        User reportedMe = newStudent(college);
        User blocked = newStudent(college);
        blocked.setBlocked(true);
        userRepository.save(blocked);
        reportRepository.save(report(viewer, iReported));
        reportRepository.save(report(reportedMe, viewer));
        ride(iReported, Direction.TO_CAMPUS, 2);
        ride(reportedMe, Direction.TO_CAMPUS, 2);
        ride(blocked, Direction.TO_CAMPUS, 2);

        assertThat(ids(Direction.TO_CAMPUS)).isEmpty();
    }

    @Test
    void leavesOutRemovedAndDeletedDrivers() {
        User removed = newStudent(college);
        removed.setRemovedAt(OffsetDateTime.now());
        userRepository.save(removed);
        User deleted = newStudent(college);
        deleted.setDeletedAt(OffsetDateTime.now());
        userRepository.save(deleted);
        ride(removed, Direction.TO_CAMPUS, 2);
        ride(deleted, Direction.TO_CAMPUS, 2);

        assertThat(ids(Direction.TO_CAMPUS)).isEmpty();
    }

    @Test
    void showsSameGenderRidesOnlyToThatGender() {
        User driver = newStudent(college);
        driver.setGender("FEMALE");
        userRepository.save(driver);
        Ride ride = ride(driver, Direction.TO_CAMPUS, 2);
        ride.setSameGenderOnly(true);
        rideRepository.save(ride);

        assertThat(ids(Direction.TO_CAMPUS)).isEmpty();
        viewer.setGender("MALE");
        userRepository.save(viewer);
        assertThat(ids(Direction.TO_CAMPUS)).isEmpty();
        viewer.setGender("FEMALE");
        userRepository.save(viewer);
        assertThat(ids(Direction.TO_CAMPUS)).containsExactly(ride.getRideId());
    }

    @Test
    void leavesOutRidesCarryingSomeoneTheViewerNeverSeesAgain() {
        User iReported = newStudent(college);
        User reportedMe = newStudent(college);
        reportRepository.save(report(viewer, iReported));
        reportRepository.save(report(reportedMe, viewer));
        carry(ride(newStudent(college), Direction.TO_CAMPUS, 2), iReported, BookingStatus.ACCEPTED);
        carry(ride(newStudent(college), Direction.TO_CAMPUS, 3), reportedMe, BookingStatus.ACCEPTED);
        Ride onlyAsked = ride(newStudent(college), Direction.TO_CAMPUS, 4);
        carry(onlyAsked, iReported, BookingStatus.PENDING);

        assertThat(ids(Direction.TO_CAMPUS)).containsExactly(onlyAsked.getRideId());
    }

    @Test
    void aDismissedReportHidesNothing_anActionedOneStillDoes() {
        User iReported = newStudent(college);
        User reportedMe = newStudent(college);
        User upheld = newStudent(college);
        reportRepository.save(closed(report(viewer, iReported), ReportStatus.DISMISSED));
        reportRepository.save(closed(report(reportedMe, viewer), ReportStatus.DISMISSED));
        reportRepository.save(closed(report(viewer, upheld), ReportStatus.ACTIONED));
        Ride mine = ride(iReported, Direction.TO_CAMPUS, 2);
        Ride theirs = ride(reportedMe, Direction.TO_CAMPUS, 3);
        Ride carrying = ride(newStudent(college), Direction.TO_CAMPUS, 4);
        carry(carrying, iReported, BookingStatus.ACCEPTED);
        ride(upheld, Direction.TO_CAMPUS, 5);
        carry(ride(newStudent(college), Direction.TO_CAMPUS, 6), upheld, BookingStatus.ACCEPTED);

        assertThat(ids(Direction.TO_CAMPUS))
                .containsExactly(mine.getRideId(), theirs.getRideId(), carrying.getRideId());
    }

    private Report closed(Report report, ReportStatus status) {
        report.setStatus(status);
        return report;
    }

    private void carry(Ride ride, User passenger, BookingStatus status) {
        Booking booking = new Booking();
        booking.setRide(ride);
        booking.setPassenger(passenger);
        booking.setSeatsRequested(1);
        booking.setPickupLat(CAMPUS_LAT);
        booking.setPickupLng(CAMPUS_LNG);
        booking.setDropLat(CAMPUS_LAT);
        booking.setDropLng(CAMPUS_LNG);
        booking.setStatus(status);
        bookingRepository.save(booking);
    }

    private Report report(User by, User about) {
        Report report = new Report();
        report.setCollegeId(college.getCollegeId());
        report.setReporterId(by.getId());
        report.setReportedId(about.getId());
        report.setBookingId(UUID.randomUUID());
        report.setReason("reason");
        return report;
    }

    private List<UUID> ids(Direction direction) {
        return boardService.board(viewer.getId(), direction).stream().map(BoardRide::rideId).toList();
    }

    private College newCollege() {
        College c = new College();
        c.setName("College");
        c.setEmailDomain(UUID.randomUUID() + ".edu");
        c.setCampusLat(CAMPUS_LAT);
        c.setCampusLng(CAMPUS_LNG);
        return collegeRepository.save(c);
    }

    private User newStudent(College of) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFullName("Student");
        user.setCollegeEmail(UUID.randomUUID() + "@test.edu");
        user.setPhoneNumber(String.valueOf(PHONE.incrementAndGet()));
        user.setCollege(of);
        return userRepository.save(user);
    }

    private Ride ride(User driver, Direction direction, int hoursFromNow) {
        Vehicle vehicle = vehicleRepository.findByOwnerId(driver.getId()).stream().findFirst().orElseGet(() -> {
            Vehicle v = new Vehicle();
            v.setOwner(driver);
            v.setNumberPlate(UUID.randomUUID().toString().substring(0, 10));
            v.setCarMake("Maruti");
            v.setCarModel("Swift");
            v.setNoOfSeats(4);
            return vehicleRepository.save(v);
        });
        GeoPoint campus = point(CAMPUS_LAT, CAMPUS_LNG);
        GeoPoint home = point(CAMPUS_LAT + 0.05, CAMPUS_LNG);

        Ride ride = new Ride();
        ride.setDriver(driver);
        ride.setVehicle(vehicle);
        ride.setPickup(direction == Direction.TO_CAMPUS ? home : campus);
        ride.setDestination(direction == Direction.TO_CAMPUS ? campus : home);
        ride.setDepartureTime(OffsetDateTime.now().plusHours(hoursFromNow));
        ride.setOfferedSeats(2);
        ride.setTotalSeats(4);
        ride.setAvailableSeats(2);
        return rideRepository.save(ride);
    }

    private static GeoPoint point(double lat, double lng) {
        GeoPointDto dto = new GeoPointDto();
        dto.setName("Place");
        dto.setAddress("Address");
        dto.setLatitude(lat);
        dto.setLongitude(lng);
        return GeoPoints.fromDto(dto);
    }
}
