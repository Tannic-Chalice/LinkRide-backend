package com.linkride.backend.vehicle;

import com.linkride.backend.entity.User;
import com.linkride.backend.entity.Vehicle;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.repository.VehicleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    private final Vehicle car = new Vehicle();
    private final VehicleRequestDTO request = new VehicleRequestDTO();

    @BeforeEach
    void rejectedCar() {
        owner.setId(UUID.randomUUID());
        car.setCarId(UUID.randomUUID());
        car.setOwner(owner);
        car.setNumberPlate("KA05MN4321");
        car.setRejectionReason("Plate is not readable");
        when(vehicleRepository.findById(car.getCarId())).thenReturn(Optional.of(car));
        lenient().when(vehicleRepository.save(car)).thenReturn(car);
        request.setNumberPlate(" ka05mn4321 ");
        request.setCarMake("Maruti");
        request.setCarModel("Swift");
        request.setNoOfSeats(4);
    }

    @Test
    void fixingARejectedCar_putsItBackInLine() {
        assertThat(vehicleService.updateVehicle(owner.getId(), car.getCarId(), request).getReviewStatus())
                .isEqualTo("PENDING");
    }

    @Test
    void approvedCar_cannotBeChanged() {
        car.setIsVerified(true);
        assertRefused(owner.getId(), "409");
    }

    @Test
    void someoneElsesCar_isNotFound() {
        assertRefused(UUID.randomUUID(), "404");
    }

    @Test
    void anotherCarsPlate_isRefused() {
        request.setNumberPlate("KA01AA0001");
        when(vehicleRepository.existsByNumberPlate("KA01AA0001")).thenReturn(true);
        assertRefused(owner.getId(), "409");
    }

    private void assertRefused(UUID caller, String status) {
        assertThatThrownBy(() -> vehicleService.updateVehicle(caller, car.getCarId(), request))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining(status);
    }
}
