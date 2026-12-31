package com.linkride.backend.safety;

import com.linkride.backend.college.College;
import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.repository.VehicleRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VehicleApprovalServiceTest {

    @Mock
    private AdminAccess adminAccess;
    @Mock
    private VehicleRepository vehicleRepository;
    @Mock
    private AdminLog adminLog;
    @InjectMocks
    private VehicleApprovalService service;

    private final UUID adminId = UUID.randomUUID();
    private final UUID collegeId = UUID.randomUUID();
    private final UUID carId = UUID.randomUUID();
    private Vehicle vehicle;

    @BeforeEach
    void setUp() {
        College college = new College();
        college.setCollegeId(collegeId);
        User owner = new User();
        owner.setId(UUID.randomUUID());
        owner.setFullName("Asha");
        owner.setCollege(college);
        vehicle = new Vehicle();
        vehicle.setCarId(carId);
        vehicle.setOwner(owner);
        vehicle.setCarMake("Maruti");
        vehicle.setCarModel("Swift");
        lenient().when(adminAccess.collegeOf(adminId)).thenReturn(collegeId);
        lenient().when(vehicleRepository.findForDecision(carId)).thenReturn(Optional.of(vehicle));
    }

    @Test
    void pending_listsThisCollegesWaitingVehicles() {
        when(vehicleRepository.findPendingForCollege(collegeId)).thenReturn(List.of(vehicle));

        assertThat(service.pending(adminId)).extracting("carId").containsExactly(carId);
    }

    @Test
    void approve_verifiesAndClearsAnEarlierRejection() {
        vehicle.setRejectionReason("Blurry plate");

        service.approve(adminId, carId, false);

        assertThat(vehicle.getIsVerified()).isTrue();
        assertThat(vehicle.getRejectionReason()).isNull();
        verify(adminLog).record(collegeId, adminId, AdminActionType.VEHICLE_APPROVED, carId,
                vehicle.getOwner().getId(), null);
    }

    @Test
    void reject_recordsTheReason() {
        vehicle.setIsVerified(true);

        service.reject(adminId, carId, "Plate does not match", false);

        assertThat(vehicle.getIsVerified()).isFalse();
        assertThat(vehicle.getRejectionReason()).isEqualTo("Plate does not match");
        verify(adminLog).record(collegeId, adminId, AdminActionType.VEHICLE_REJECTED, carId,
                vehicle.getOwner().getId(), "Plate does not match");
    }

    @Test
    void onlyIfPending_decidesACarThatIsStillWaiting() {
        service.approve(adminId, carId, true);

        assertThat(vehicle.getIsVerified()).isTrue();
    }

    @Test
    void onlyIfPending_leavesAnApprovedCarAlone() {
        vehicle.setIsVerified(true);

        assertConflict(() -> service.reject(adminId, carId, "Too late", true));
        assertThat(vehicle.getIsVerified()).isTrue();
        assertThat(vehicle.getRejectionReason()).isNull();
        verifyNoInteractions(adminLog);
    }

    @Test
    void onlyIfPending_leavesARejectedCarAlone() {
        vehicle.setRejectionReason("Blurry plate");

        assertConflict(() -> service.approve(adminId, carId, true));
        assertThat(vehicle.getIsVerified()).isNotEqualTo(Boolean.TRUE);
        assertThat(vehicle.getRejectionReason()).isEqualTo("Blurry plate");
        verifyNoInteractions(adminLog);
    }

    private void assertConflict(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void anotherCollegesVehicle_is404AndUntouched() {
        vehicle.getOwner().getCollege().setCollegeId(UUID.randomUUID());

        assertThatThrownBy(() -> service.approve(adminId, carId, false))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThat(vehicle.getIsVerified()).isFalse();
    }
}
