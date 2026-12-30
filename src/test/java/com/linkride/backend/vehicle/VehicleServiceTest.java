package com.linkride.backend.vehicle;

import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.repository.VehicleRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VehicleServiceTest {

    @Mock
    private VehicleRepository vehicleRepository;
    @Mock
    private UserRepository userRepository;
    @InjectMocks
    private VehicleService vehicleService;

    private final User owner = new User();

    @BeforeEach
    void signIn() {
        owner.setId(UUID.randomUUID());
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(owner.getId().toString(), null, List.of()));
        when(userRepository.findById(owner.getId())).thenReturn(Optional.of(owner));
        lenient().when(vehicleRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    private Vehicle existing(User by, String rejectionReason) {
        Vehicle vehicle = new Vehicle();
        vehicle.setCarId(UUID.randomUUID());
        vehicle.setOwner(by);
        vehicle.setNumberPlate("KA01AB1234");
        vehicle.setRejectionReason(rejectionReason);
        when(vehicleRepository.findByNumberPlate("KA01AB1234")).thenReturn(Optional.of(vehicle));
        return vehicle;
    }

    private static VehicleRequestDTO request() {
        VehicleRequestDTO request = new VehicleRequestDTO();
        request.setNumberPlate("ka01ab1234");
        request.setCarMake("Maruti");
        request.setCarModel("Swift");
        request.setNoOfSeats(4);
        return request;
    }

    @Test
    void ownerCanSendARejectedCarAgain() {
        Vehicle rejected = existing(owner, "Wrong model");

        VehicleResponseDTO response = vehicleService.registerVehicle(request());

        assertThat(response.getCarId()).isEqualTo(rejected.getCarId());
        assertThat(rejected.getRejectionReason()).isNull();
        assertThat(rejected.getCarModel()).isEqualTo("Swift");
        assertThat(rejected.getIsVerified()).isFalse();
    }

    @Test
    void aPlateThatWasNotRejected_isStillTaken() {
        existing(owner, null);

        assertConflict();
    }

    @Test
    void someoneElsesRejectedPlate_isStillTaken() {
        User other = new User();
        other.setId(UUID.randomUUID());
        existing(other, "Wrong model");

        assertConflict();
    }

    private void assertConflict() {
        assertThatThrownBy(() -> vehicleService.registerVehicle(request()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }
}
