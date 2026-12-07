package pt.ua.tqs.flexmotion_cycles.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

class VehicleTypeTest {

    @ParameterizedTest
    @EnumSource(value = VehicleType.class,
            names = {"WHEELCHAIR_BIKE", "HANDBIKE", "ADAPTED_TRICYCLE"})
    @Requirement("FM-34")
    void accessibleTypesSayWhoTheySuit(VehicleType type) {
        assertThat(type.isAccessible()).isTrue();
        assertThat(type.getDescription()).isNotBlank();
    }

    @ParameterizedTest
    @EnumSource(value = VehicleType.class, names = {"E_BIKE", "CARGO_E_BIKE"})
    @Requirement("FM-34")
    void conventionalTypesAreNotAccessibleButHaveADescription(VehicleType type) {
        assertThat(type.isAccessible()).isFalse();
        assertThat(type.getDescription()).isNotBlank();
    }

    @Test
    @Requirement("FM-34")
    void accessibleTypesAreListedInDeclarationOrder() {
        assertThat(VehicleType.accessibleTypes()).containsExactly(VehicleType.WHEELCHAIR_BIKE,
                VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE);
    }
}
