package pt.ua.tqs.flexmotion_cycles.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.util.EnumSet;

import org.junit.jupiter.api.Test;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

class StationTest {

    private static final GeoPoint VALE_CLARO_CENTRE = new GeoPoint(40.6405, -8.6538);

    @Test
    @Requirement("FM-41")
    void conventionalStationAllowsTheConventionalTypesUntilTheyAreSet() {
        Station station = Station.conventional("Central", VALE_CLARO_CENTRE, 10, 10.0);

        assertThat(station.getAllowedTypes())
                .containsExactlyInAnyOrder(VehicleType.E_BIKE, VehicleType.CARGO_E_BIKE);
    }

    @Test
    @Requirement("FM-41")
    void accessibleHubAllowsTheAccessibleTypesUntilTheyAreSet() {
        Station hub = Station.accessible("Riverside Hub", VALE_CLARO_CENTRE, 6, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));

        assertThat(hub.getAllowedTypes()).containsExactlyInAnyOrder(
                VehicleType.WHEELCHAIR_BIKE, VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE);
    }

    @Test
    @Requirement("FM-41")
    void rulesOfUseReplaceTheCapacityAndTheAllowedTypes() {
        Station station = Station.conventional("Central", VALE_CLARO_CENTRE, 10, 10.0);

        station.changeRulesOfUse(20, EnumSet.of(VehicleType.CARGO_E_BIKE));

        assertThat(station.getDockCapacity()).isEqualTo(20);
        assertThat(station.getAllowedTypes()).containsExactly(VehicleType.CARGO_E_BIKE);
    }
}
