package pt.ua.tqs.flexmotion_cycles.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import org.junit.jupiter.api.Test;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

class SupportNeedTest {

    private static final String TRANSFER = "Help with the transfer from a wheelchair";

    @Test
    @Requirement("FM-35")
    void givesAccessOnlyToItsEligibleTypes() {
        SupportNeed transfer = new SupportNeed(TRANSFER,
                Set.of(VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE));

        assertThat(transfer.getName()).isEqualTo(TRANSFER);
        assertThat(transfer.isEligibleFor(VehicleType.HANDBIKE)).isTrue();
        assertThat(transfer.isEligibleFor(VehicleType.ADAPTED_TRICYCLE)).isTrue();
        assertThat(transfer.isEligibleFor(VehicleType.WHEELCHAIR_BIKE)).isFalse();
    }

    @Test
    @Requirement("FM-35")
    void changingTheEligibleTypesReplacesThem() {
        SupportNeed transfer = new SupportNeed(TRANSFER, Set.of(VehicleType.HANDBIKE));

        transfer.changeEligibleTypes(Set.of(VehicleType.WHEELCHAIR_BIKE));

        assertThat(transfer.getEligibleTypes()).containsExactly(VehicleType.WHEELCHAIR_BIKE);
        assertThat(transfer.isEligibleFor(VehicleType.HANDBIKE)).isFalse();
    }

    @Test
    @Requirement("FM-35")
    void itsEligibleTypesCannotBeChangedFromOutside() {
        SupportNeed transfer = new SupportNeed(TRANSFER, Set.of(VehicleType.HANDBIKE));
        Set<VehicleType> types = transfer.getEligibleTypes();

        assertThatThrownBy(() -> types.add(VehicleType.E_BIKE))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @Requirement("FM-35")
    void aSupportNeedHasAName() {
        Set<VehicleType> handbike = Set.of(VehicleType.HANDBIKE);

        assertThatThrownBy(() -> new SupportNeed(null, handbike))
                .isInstanceOf(NullPointerException.class);
    }
}
