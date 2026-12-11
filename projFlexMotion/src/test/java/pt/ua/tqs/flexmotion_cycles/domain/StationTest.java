package pt.ua.tqs.flexmotion_cycles.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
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

    private static Station marginal() {
        return Station.accessible("Marginal", new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
    }

    private static User operator(String email) {
        User operator = new User("Bruno Lopes", email, "hash", LocalDate.of(1994, 3, 2));
        operator.changeRole(Role.OPERATOR);
        return operator;
    }

    @Test
    @Requirement("FM-35")
    void anOperatorStaffsAHubOnlyOnce() {
        Station hub = marginal();

        hub.addTechnician(operator("bruno@valeclaro.test"));
        hub.addTechnician(operator("bruno@valeclaro.test"));

        assertThat(hub.getTechnicians()).hasSize(1);
        assertThat(hub.isStaffedBy("bruno@valeclaro.test")).isTrue();
        assertThat(hub.isStaffedBy("marta@valeclaro.test")).isFalse();
    }

    @Test
    @Requirement("FM-35")
    void aRemovedTechnicianNoLongerStaffsTheHub() {
        Station hub = marginal();
        hub.addTechnician(operator("bruno@valeclaro.test"));
        hub.addTechnician(operator("marta@valeclaro.test"));

        hub.removeTechnician(operator("bruno@valeclaro.test"));

        assertThat(hub.isStaffedBy("bruno@valeclaro.test")).isFalse();
        assertThat(hub.isStaffedBy("marta@valeclaro.test")).isTrue();
    }
}
