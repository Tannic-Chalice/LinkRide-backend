package com.linkride.backend.commute;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.college.College;
import com.linkride.backend.entity.User;
import com.linkride.backend.notification.NotificationEvent;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.safety.ReportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FollowUpServiceTest {

    private static final FollowUpRequest REQUEST =
            new FollowUpRequest(FollowUpKind.ITEM_LEFT_BEHIND, "  A blue bottle ");

    @Mock
    private BookingRepository bookings;
    @Mock
    private UserRepository users;
    @Mock
    private ReportRepository reports;
    @Mock
    private CommuteRepository commutes;
    @Mock
    private ApplicationEventPublisher events;

    private FollowUpService service;
    private User driver;
    private User rider;
    private Booking booking;

    @BeforeEach
    void setUp() {
        service = new FollowUpService(bookings, users, reports, commutes, events, 7);
        College college = new College();
        college.setCollegeId(UUID.randomUUID());
        driver = student("Dana", college);
        rider = student("Ravi", college);
        Ride ride = new Ride();
        ride.setDriver(driver);
        ride.setDepartureTime(OffsetDateTime.now().minusDays(1));
        booking = new Booking();
        booking.setBookingId(UUID.randomUUID());
        booking.setRide(ride);
        booking.setPassenger(rider);
        booking.setStatus(BookingStatus.COMPLETED);
        lenient().when(bookings.findById(booking.getBookingId())).thenReturn(Optional.of(booking));
        lenient().when(commutes.claimFollowUp(any(), any())).thenReturn(1);
    }

    private User student(String name, College college) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFullName(name);
        user.setCollege(college);
        lenient().when(users.findById(user.getId())).thenReturn(Optional.of(user));
        return user;
    }

    private void refused(UUID sender, String status) {
        assertThatThrownBy(() -> service.send(sender, booking.getBookingId(), REQUEST))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining(status);
        verify(events, never()).publishEvent(any());
    }

    @Test
    void eitherSideReachesTheOther() {
        service.send(rider.getId(), booking.getBookingId(), REQUEST);
        service.send(driver.getId(), booking.getBookingId(), REQUEST);

        ArgumentCaptor<NotificationEvent> sent = ArgumentCaptor.forClass(NotificationEvent.class);
        verify(events, org.mockito.Mockito.times(2)).publishEvent(sent.capture());
        assertThat(sent.getAllValues()).extracting(NotificationEvent::recipientUserId)
                .containsExactly(driver.getId(), rider.getId());
        assertThat(sent.getAllValues().get(0).type()).isEqualTo("RIDE_FOLLOW_UP");
        assertThat(sent.getAllValues().get(0).body()).isEqualTo("Ravi: A blue bottle");
    }

    @Test
    void aStrangerFindsNothing() {
        refused(UUID.randomUUID(), "404");
    }

    @Test
    void aReportKeepsThemApart() {
        when(reports.hiddenFrom(rider.getId())).thenReturn(Set.of(driver.getId()));

        refused(rider.getId(), "404");
    }

    @Test
    void onlySomeoneWhoWasOnAFinishedRide() {
        booking.setStatus(BookingStatus.NO_SHOW);

        refused(rider.getId(), "409");
    }

    @Test
    void notLongAfterwards() {
        booking.getRide().setDepartureTime(OffsetDateTime.now().minusDays(8));

        refused(rider.getId(), "409");
    }

    @Test
    void onlyOncePerPersonPerRide() {
        when(commutes.claimFollowUp(booking.getBookingId(), rider.getId())).thenReturn(0);

        refused(rider.getId(), "409");
    }

    @Test
    void aSuspendedStudentCannotReachOthers() {
        rider.setSuspendedUntil(OffsetDateTime.now().plusDays(1));

        refused(rider.getId(), "403");
    }

    @Test
    void nothingIsSentToADeletedAccount() {
        driver.setDeletedAt(OffsetDateTime.now());

        refused(rider.getId(), "409");
    }
}
