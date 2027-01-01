package com.linkride.backend.account;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.College;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.notification.DeviceTokenRepository;
import com.linkride.backend.notification.NotificationPreferenceRepository;
import com.linkride.backend.notification.NotificationRepository;
import com.linkride.backend.repository.FavoriteRepository;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.repository.VehicleRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.safety.CollegeAdmin;
import com.linkride.backend.safety.CollegeAdminRepository;
import com.linkride.backend.safety.RestrictionService;
import com.linkride.backend.safety.SosEventRepository;
import com.linkride.backend.safety.TripLinkRepository;
import com.linkride.backend.safety.TrustedContactRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Mock private UserRepository userRepository;
    @Mock private SupabaseAccounts supabase;
    @Mock
    private PhotoStorage photos;
    @Mock private RideRepository rideRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private VehicleRepository vehicleRepository;
    @Mock private FavoriteRepository favoriteRepository;
    @Mock private DeviceTokenRepository deviceTokenRepository;
    @Mock private NotificationRepository notificationRepository;
    @Mock private NotificationPreferenceRepository preferenceRepository;
    @Mock private CollegeAdminRepository adminRepository;
    @Mock private RestrictionService restrictions;
    @Mock private RestrictionHolds holds;
    @Mock private TrustedContactRepository trustedContacts;
    @Mock private TripLinkRepository tripLinks;
    @Mock private SosEventRepository sosEvents;
    @Mock private com.linkride.backend.safety.AdminLog adminLog;
    @InjectMocks private AccountService service;

    private final User student = new User();
    private final College college = new College();
    private final Vehicle car = new Vehicle();

    @BeforeEach
    void setUp() {
        student.setId(UUID.randomUUID());
        student.setFullName("Asha Rao");
        student.setCollegeEmail("asha@college.edu");
        student.setPhoneNumber("9876543210");
        student.setGender("F");
        student.setUpiId("asha@okbank");
        student.setCollege(college);
        car.setNumberPlate("KA01AB1234");
        lenient().when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));
        lenient().when(supabase.passwordIsCorrect("asha@college.edu", "secret")).thenReturn(true);
        lenient().when(vehicleRepository.findByOwnerId(student.getId())).thenReturn(List.of(car));
    }

    private static Ride ride(RideStatus status) {
        Ride ride = new Ride();
        ride.setStatus(status);
        return ride;
    }

    private void delete() {
        service.delete(student.getId(), "secret");
    }

    @Test
    void delete_removesIdentityAndLogin_butKeepsTheCollege() {
        delete();

        assertThat(student.getFullName()).isEqualTo("Deleted user");
        assertThat(student.getCollegeEmail()).doesNotContain("asha");
        assertThat(student.getPhoneNumber()).doesNotContain("98765");
        assertThat(student.getGender()).isNull();
        assertThat(student.getUpiId()).isNull();
        assertThat(student.getCollege()).isSameAs(college);
        assertThat(student.getDeletedAt()).isNotNull();
        verify(photos).deleteAll(student.getId().toString());
        verify(userRepository).swapPhoto(student.getId(), null);
        assertThat(car.getNumberPlate()).doesNotContain("KA01");
        assertThat(car.getIsActive()).isFalse();
        verify(holds).keep(student);
        verify(restrictions).withdraw(student.getId(), null);
        verify(supabase).deleteUser(student.getId());
    }

    @Test
    void delete_withTheWrongPassword_changesNothing() {
        assertThatThrownBy(() -> service.delete(student.getId(), "guess"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(student.getFullName()).isEqualTo("Asha Rao");
        verify(supabase, never()).deleteUser(any());
    }

    @Test
    void delete_whileDrivingARideInProgress_isRefused() {
        when(rideRepository.findByDriver_IdIn(List.of(student.getId())))
                .thenReturn(List.of(ride(RideStatus.IN_PROGRESS)));

        assertConflict();
    }

    @Test
    void delete_whileRidingInARideInProgress_isRefused() {
        Booking booking = new Booking();
        booking.setStatus(BookingStatus.CHECKED_IN);
        booking.setRide(ride(RideStatus.IN_PROGRESS));
        when(bookingRepository.findByPassenger_Id(student.getId())).thenReturn(List.of(booking));

        assertConflict();
    }

    private void assertConflict() {
        assertThatThrownBy(this::delete)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        verify(supabase, never()).deleteUser(any());
    }

    @Test
    void delete_removesTheTrustedContactTripLinksAndPhoneLocations() {
        delete();

        verify(trustedContacts).deleteById(student.getId());
        verify(tripLinks).deleteByCreatedBy(student.getId());
        verify(sosEvents).eraseRaiserLocation(student.getId());
    }

    @Test
    void delete_byTheLastOwnerOfACollege_isRefused() {
        CollegeAdmin row = new CollegeAdmin();
        row.setUserId(student.getId());
        row.setCollegeId(college.getCollegeId());
        row.setOwner(true);
        when(adminRepository.findById(student.getId())).thenReturn(Optional.of(row));
        when(adminRepository.lockOwners(college.getCollegeId())).thenReturn(List.of(row));

        assertConflict();
    }

    @Test
    void logoutEverywhere_endsSessionsDropsPushTokensAndRemembersWhen() {
        service.logoutEverywhere(student.getId(), "token");

        verify(supabase).logoutEverywhere("token");
        verify(deviceTokenRepository).deleteByUserId(student.getId());
        assertThat(student.getSignedOutBefore()).isNotNull();
    }

    @Test
    void deleteByPassword_findsTheAccountByEmailAndDeletesIt() {
        when(userRepository.findByCollegeEmailIgnoreCase("Asha@College.edu")).thenReturn(Optional.of(student));
        when(supabase.passwordIsCorrect("Asha@College.edu", "secret")).thenReturn(true);

        service.deleteByPassword("  Asha@College.edu ", "secret");

        assertThat(student.getDeletedAt()).isNotNull();
        verify(supabase).deleteUser(student.getId());
    }

    @Test
    void deleteByPassword_refusesWrongPasswordUnknownEmailAndDeletedAccountAlike() {
        lenient().when(userRepository.findByCollegeEmailIgnoreCase("asha@college.edu")).thenReturn(Optional.of(student));
        lenient().when(userRepository.findByCollegeEmailIgnoreCase("nobody@college.edu")).thenReturn(Optional.empty());

        assertRefused("asha@college.edu", "guess");
        assertRefused("nobody@college.edu", "secret");
        student.setDeletedAt(java.time.OffsetDateTime.now());
        assertRefused("asha@college.edu", "secret");

        verify(supabase, never()).deleteUser(any());
    }

    private void assertRefused(String email, String password) {
        assertThatThrownBy(() -> service.deleteByPassword(email, password))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid email or password");
    }

    /** Otherwise an email with an account takes longer to refuse than one without. */
    @Test
    void deleteByPassword_checksThePasswordEvenForAnUnknownEmail() {
        assertRefused("nobody@college.edu", "secret");

        verify(supabase).passwordIsCorrect("nobody@college.edu", "secret");
    }
}
