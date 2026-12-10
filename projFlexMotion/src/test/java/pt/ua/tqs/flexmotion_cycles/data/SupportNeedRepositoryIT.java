package pt.ua.tqs.flexmotion_cycles.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class SupportNeedRepositoryIT {

    private static final String TRANSFER = "Help with the transfer from a wheelchair";
    private static final String OWN_WHEELCHAIR = "Rides in their own wheelchair";

    @Autowired
    private SupportNeedRepository supportNeedRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @Requirement("FM-35")
    void keepsTheEligibleTypesOfASupportNeed() {
        Long id = supportNeedRepository.saveAndFlush(new SupportNeed(TRANSFER,
                Set.of(VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE))).getId();
        entityManager.clear();

        SupportNeed found = supportNeedRepository.findById(id).orElseThrow();

        assertThat(found.getName()).isEqualTo(TRANSFER);
        assertThat(found.getEligibleTypes())
                .containsExactlyInAnyOrder(VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE);
    }

    @Test
    @Requirement("FM-35")
    void findsANameWhateverItsCase() {
        supportNeedRepository.save(new SupportNeed(TRANSFER, Set.of(VehicleType.HANDBIKE)));

        assertThat(supportNeedRepository.existsByNameIgnoreCase(TRANSFER.toUpperCase()))
                .isTrue();
        assertThat(supportNeedRepository.existsByNameIgnoreCase(OWN_WHEELCHAIR)).isFalse();
    }

    @Test
    @Requirement("FM-35")
    void refusesTwoSupportNeedsWithTheSameName() {
        supportNeedRepository.saveAndFlush(
                new SupportNeed(TRANSFER, Set.of(VehicleType.HANDBIKE)));
        SupportNeed again = new SupportNeed(TRANSFER, Set.of(VehicleType.ADAPTED_TRICYCLE));

        assertThatThrownBy(() -> supportNeedRepository.saveAndFlush(again))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Requirement("FM-35")
    void listsTheSupportNeedsByName() {
        supportNeedRepository.save(
                new SupportNeed(OWN_WHEELCHAIR, Set.of(VehicleType.WHEELCHAIR_BIKE)));
        supportNeedRepository.save(new SupportNeed(TRANSFER, Set.of(VehicleType.HANDBIKE)));

        assertThat(supportNeedRepository.findAllByOrderByNameAsc())
                .extracting(SupportNeed::getName)
                .containsExactly(TRANSFER, OWN_WHEELCHAIR);
    }
}
