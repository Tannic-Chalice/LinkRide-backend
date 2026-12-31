package com.linkride.backend.admin;

import com.linkride.backend.booking.Booking;
import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.booking.BookingService;
import com.linkride.backend.booking.BookingStatus;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.enums.UserRole;
import com.linkride.backend.notification.NotificationCategory;
import com.linkride.backend.notification.NotificationEvent;
import com.linkride.backend.report.Report;
import com.linkride.backend.report.ReportRepository;
import com.linkride.backend.report.ReportStatus;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.repository.VehicleRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.RideService;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.vehicle.VehicleResponseDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** What college staff can do. {@code AccountAccessInterceptor} lets only admins reach it. */
@Service
@RequiredArgsConstructor
public class AdminService {

    private final VehicleRepository vehicleRepository;
    private final ReportRepository reportRepository;
    private final UserRepository userRepository;
    private final RideRepository rideRepository;
    private final BookingRepository bookingRepository;
    private final RideService rideService;
    private final BookingService bookingService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public List<VehicleResponseDTO> listVehiclesToReview() {
        return vehicleRepository.findWaitingForReview().stream().map(VehicleResponseDTO::from).toList();
    }

    @Transactional
    public VehicleResponseDTO approveVehicle(UUID adminId, UUID vehicleId) {
        Vehicle vehicle = findVehicleToReview(vehicleId);
        // Rides are created against the owner's one active, verified car, so this replaces the old one.
        for (Vehicle other : vehicleRepository.findByOwnerId(vehicle.getOwner().getId())) {
            if (!other.getCarId().equals(vehicleId) && Boolean.TRUE.equals(other.getIsVerified())) {
                other.setIsActive(false);
                vehicleRepository.save(other);
            }
        }
        vehicle.setIsVerified(true);
        vehicle.setRejectionReason(null);
        review(vehicle, adminId);
        notify(vehicle.getOwner(), "VEHICLE_APPROVED", "Your car is approved",
                vehicle.getNumberPlate() + " can now offer rides.", "VEHICLE", vehicleId);
        return VehicleResponseDTO.from(vehicle);
    }

    @Transactional
    public VehicleResponseDTO rejectVehicle(UUID adminId, UUID vehicleId, String reason) {
        Vehicle vehicle = findVehicleToReview(vehicleId);
        vehicle.setRejectionReason(reason.trim());
        review(vehicle, adminId);
        notify(vehicle.getOwner(), "VEHICLE_REJECTED", "Your car was not approved",
                reason.trim(), "VEHICLE", vehicleId);
        return VehicleResponseDTO.from(vehicle);
    }

    private Vehicle findVehicleToReview(UUID vehicleId) {
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Car not found"));
        if (Boolean.TRUE.equals(vehicle.getIsVerified()) || vehicle.getRejectionReason() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This car was already reviewed");
        }
        return vehicle;
    }

    private void review(Vehicle vehicle, UUID adminId) {
        vehicle.setReviewedAt(OffsetDateTime.now());
        vehicle.setReviewedBy(adminId);
        vehicleRepository.save(vehicle);
    }

    @Transactional(readOnly = true)
    public List<AdminReportResponse> listReports(ReportStatus status) {
        List<Report> reports = status == null
                ? reportRepository.findAllByOrderByCreatedAtDesc()
                : reportRepository.findByStatusOrderByCreatedAtDesc(status);
        return reports.stream().map(AdminReportResponse::from).toList();
    }

    @Transactional
    public AdminReportResponse closeReport(UUID adminId, UUID reportId, ReportStatus outcome) {
        if (outcome == ReportStatus.OPEN) {
            throw new IllegalArgumentException("Choose ACTIONED or DISMISSED");
        }
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));
        if (report.getStatus() != ReportStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This report is already closed");
        }
        report.setStatus(outcome);
        report.setResolvedAt(OffsetDateTime.now());
        report.setResolvedBy(adminId);
        return AdminReportResponse.from(reportRepository.save(report));
    }

    /** Pauses the account, and cancels what it had planned before {@code until}. */
    @Transactional
    public void suspendUser(UUID userId, OffsetDateTime until) {
        User user = findStudent(userId);
        user.setSuspendedUntil(until);
        userRepository.save(user);
        cancelPlans(user, until);
    }

    /** Pauses the account until an admin reinstates it, and cancels everything it had planned. */
    @Transactional
    public void blockUser(UUID userId) {
        User user = findStudent(userId);
        user.setBlocked(true);
        userRepository.save(user);
        cancelPlans(user, null);
    }

    @Transactional
    public void reinstateUser(UUID userId) {
        User user = findStudent(userId);
        user.setBlocked(false);
        user.setSuspendedUntil(null);
        userRepository.save(user);
        notify(user, "ACCOUNT_REINSTATED", "You are back", "Your college has opened your account again.", null, null);
    }

    private User findStudent(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (user.getRole() == UserRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An admin account cannot be paused");
        }
        return user;
    }

    private void cancelPlans(User user, OffsetDateTime until) {
        for (Ride ride : rideRepository.findByDriver_IdOrderByDepartureTimeDesc(user.getId())) {
            if (isPlanned(ride, until)) {
                rideService.cancelRide(user.getId(), ride.getRideId());
            }
        }
        for (Booking booking : bookingRepository.findByPassenger_Id(user.getId())) {
            boolean open = booking.getStatus() == BookingStatus.PENDING || booking.getStatus() == BookingStatus.ACCEPTED;
            if (open && isPlanned(booking.getRide(), until)) {
                bookingService.cancelBooking(user.getId(), booking.getBookingId());
            }
        }
    }

    private boolean isPlanned(Ride ride, OffsetDateTime until) {
        return ride.getStatus() == RideStatus.SCHEDULED
                && (until == null || ride.getDepartureTime().isBefore(until));
    }

    private void notify(User user, String type, String title, String body, String entityType, UUID entityId) {
        eventPublisher.publishEvent(new NotificationEvent(
                user.getId(), NotificationCategory.SYSTEM, type, title, body, entityType, entityId));
    }
}
