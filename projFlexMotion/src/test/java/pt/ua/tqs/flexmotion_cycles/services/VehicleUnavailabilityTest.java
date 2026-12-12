package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@ExtendWith(MockitoExtension.class)
class VehicleUnavailabilityTest {

    @Mock
    private ApplicationEventPublisher events;

    private VehicleUnavailability unavailability;

    @BeforeEach
    void setUp() {
        unavailability = new VehicleUnavailability(events);
    }

    @Test
    @Requirement("FM-24")
    void anAvailableVehicleHasItsBookingsReallocatedThenMovesToMaintenance() {
        Vehicle vehicle = vehicleIn(VehicleState.AVAILABLE);

        unavailability.moveToMaintenance(vehicle);

        verify(events).publishEvent(new VehicleUnavailableEvent(vehicle));
        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    /** The listener releases a reserved vehicle before it moves to MAINTENANCE (BR23). */
    @Test
    @Requirement("FM-24")
    void aReservedVehicleIsReleasedByTheListenerThenMovesToMaintenance() {
        Vehicle vehicle = vehicleIn(VehicleState.RESERVED);
        doAnswer(invocation -> {
            vehicle.setState(VehicleState.AVAILABLE);
            return null;
        }).when(events).publishEvent(new VehicleUnavailableEvent(vehicle));

        unavailability.moveToMaintenance(vehicle);

        assertThat(vehicle.getState()).isEqualTo(VehicleState.MAINTENANCE);
    }

    @ParameterizedTest
    @EnumSource(value = VehicleState.class, names = {"IN_USE", "MAINTENANCE", "REMOVED"})
    @Requirement("FM-24")
    void aVehicleInUseOrAlreadyOutOfServiceIsLeftAsItIs(VehicleState state) {
        Vehicle vehicle = vehicleIn(state);

        unavailability.moveToMaintenance(vehicle);

        verifyNoInteractions(events);
        assertThat(vehicle.getState()).isEqualTo(state);
    }

    private static Vehicle vehicleIn(VehicleState state) {
        Vehicle vehicle = new Vehicle("EB-01", VehicleType.E_BIKE, null);
        vehicle.setState(state);
        return vehicle;
    }
}
