package pt.ua.tqs.flexmotion_cycles.domain;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;

class PassengerTest {

    private static final Set<SupportNeed> ONE_NEED =
            Set.of(TestPassengers.needFor(VehicleType.HANDBIKE));

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    @Requirement("FM-35")
    void aPassengerMustBeNamed(String name) {
        assertThatThrownBy(() -> new Passenger(name, false, ONE_NEED, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** BR19: a passenger without a support need is refused. */
    @Test
    @Requirement("FM-35")
    void aPassengerHasAtLeastOneSupportNeed() {
        Set<SupportNeed> noNeeds = Set.of();

        assertThatThrownBy(() -> new Passenger(TestPassengers.PASSENGER_NAME, true, noNeeds,
                null)).isInstanceOf(IllegalArgumentException.class);
    }
}
