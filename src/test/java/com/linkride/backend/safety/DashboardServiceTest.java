package com.linkride.backend.safety;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeRepository;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.location.GeoPoint;
import com.linkride.backend.location.GeoPointDto;
import com.linkride.backend.location.GeoPoints;
import com.linkride.backend.notification.DeliveryStatus;
import com.linkride.backend.notification.Notification;
import com.linkride.backend.notification.NotificationCategory;
import com.linkride.backend.notification.NotificationRepository;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.repository.VehicleRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/** The totals are count queries, so they are checked against a real database. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {"spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"})
@Testcontainers(disabledWithoutDocker = true)
@Import({DashboardService.class, AdminAccess.class, AdminLog.class})
class DashboardServiceTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    private static final AtomicLong PHONE = new AtomicLong(9_300_000_000L);

    @Autowired
    private DashboardService dashboard;
    @Autowired
    private CollegeRepository collegeRepository;
    @Autowired
    private CollegeAdminRepository adminRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private VehicleRepository vehicleRepository;
    @Autowired
    private RideRepository rideRepository;
    @Autowired
    private BookingRepository bookingRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private AdminActionRepository actionRepository;

    private College college;
    private User admin;

    @BeforeEach
    void setUp() {
        college = newCollege();
        admin = newUser(college);
        CollegeAdmin row = new CollegeAdmin();
        row.setUserId(admin.getId());
        row.setCollegeId(college.getCollegeId());
        adminRepository.save(row);
    }

    @Test
    void newCollege_isAllZeros() {
        assertThat(dashboard.totals(admin.getId(), null, null)).isEqualTo(new Totals(0, 0, 0));
    }

    @Test
    void countsStudentsSharedRidesAndFilledSeatsOfThisCollegeOnly() {
        User driver = newUser(college);
        User rider = newUser(college);
        Ride shared = ride(driver, RideStatus.COMPLETED, -1);
        newUser(college).setRemovedAt(OffsetDateTime.now()); // no longer a student
        booking(shared, rider, BookingStatus.COMPLETED, 2);
        booking(shared, newUser(college), BookingStatus.NO_SHOW, 1);
        booking(shared, newUser(college), BookingStatus.CANCELLED, 1);
        ride(driver, RideStatus.COMPLETED, -1); // nobody rode along
        ride(driver, RideStatus.CANCELLED, -1);
        booking(ride(driver, RideStatus.COMPLETED, -90), rider, BookingStatus.COMPLETED, 1); // before the period
        User elsewhere = newUser(newCollege());
        booking(ride(elsewhere, RideStatus.COMPLETED, -1), newUser(elsewhere.getCollege()), BookingStatus.COMPLETED, 3);

        assertThat(dashboard.totals(admin.getId(), null, null)).isEqualTo(new Totals(4, 1, 2));
        assertThat(dashboard.totals(admin.getId(), OffsetDateTime.now().minusDays(120), null))
                .isEqualTo(new Totals(4, 2, 3));
    }

    @Test
    void announcement_reachesEveryStudentOfTheCollegeWithoutAPush() {
        User one = newUser(college);
        User two = newUser(college);
        User elsewhere = newUser(newCollege());

        assertThat(dashboard.announce(admin.getId(), "Holiday", "Campus is closed on Friday")).isEqualTo(2);
        assertThat(actionRepository.findAll()).singleElement().satisfies(action -> {
            assertThat(action.getAction()).isEqualTo(AdminActionType.ANNOUNCEMENT_SENT);
            assertThat(action.getDetail()).isEqualTo("Holiday");
        });

        assertThat(notificationRepository.findAll())
                .filteredOn(n -> n.getType().equals("COLLEGE_ANNOUNCEMENT"))
                .extracting(Notification::getRecipientUserId)
                .containsExactlyInAnyOrder(one.getId(), two.getId())
                .doesNotContain(elsewhere.getId(), admin.getId());
        assertThat(notificationRepository.findAll()).allSatisfy(n -> {
            assertThat(n.getCategory()).isEqualTo(NotificationCategory.COMMUNITY);
            assertThat(n.getDeliveryStatus()).isEqualTo(DeliveryStatus.SKIPPED);
        });
    }

    private College newCollege() {
        College c = new College();
        c.setName("College");
        c.setEmailDomain(UUID.randomUUID() + ".edu");
        return collegeRepository.save(c);
    }

    private User newUser(College of) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFullName("Student");
        user.setCollegeEmail(UUID.randomUUID() + "@test.edu");
        user.setPhoneNumber(String.valueOf(PHONE.incrementAndGet()));
        user.setCollege(of);
        return userRepository.save(user);
    }

    private Ride ride(User driver, RideStatus status, int daysFromNow) {
        Vehicle vehicle = vehicleRepository.findByOwnerId(driver.getId()).stream().findFirst().orElseGet(() -> {
            Vehicle v = new Vehicle();
            v.setOwner(driver);
            v.setNumberPlate(UUID.randomUUID().toString().substring(0, 10));
            v.setCarMake("Maruti");
            v.setCarModel("Swift");
            v.setNoOfSeats(4);
            return vehicleRepository.save(v);
        });
        Ride ride = new Ride();
        ride.setDriver(driver);
        ride.setVehicle(vehicle);
        ride.setPickup(place());
        ride.setDestination(place());
        ride.setStatus(status);
        ride.setDepartureTime(OffsetDateTime.now().plusDays(daysFromNow));
        ride.setOfferedSeats(3);
        ride.setTotalSeats(4);
        ride.setAvailableSeats(3);
        return rideRepository.save(ride);
    }

    private static GeoPoint place() {
        GeoPointDto dto = new GeoPointDto();
        dto.setName("Place");
        dto.setAddress("Address");
        dto.setLatitude(12.9);
        dto.setLongitude(77.5);
        return GeoPoints.fromDto(dto);
    }

    private void booking(Ride ride, User passenger, BookingStatus status, int seats) {
        Booking booking = new Booking();
        booking.setRide(ride);
        booking.setPassenger(passenger);
        booking.setStatus(status);
        booking.setSeatsRequested(seats);
        booking.setPickupLat(12.9);
        booking.setPickupLng(77.5);
        booking.setDropLat(12.9);
        booking.setDropLng(77.5);
        bookingRepository.save(booking);
    }
}
