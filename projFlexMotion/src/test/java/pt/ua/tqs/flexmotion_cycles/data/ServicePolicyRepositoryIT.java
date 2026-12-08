package pt.ua.tqs.flexmotion_cycles.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.domain.ServicePolicy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class ServicePolicyRepositoryIT {

    private static final Instant FIRST_CHANGE = Instant.parse("2026-11-22T09:00:00Z");
    private static final Instant SECOND_CHANGE = Instant.parse("2026-11-22T10:30:00Z");

    @Autowired
    private ServicePolicyRepository servicePolicyRepository;

    @Test
    @Requirement("FM-41")
    void policyInForceIsTheLatestValidAtThatInstant() {
        servicePolicyRepository.save(new ServicePolicy(120, FIRST_CHANGE));
        servicePolicyRepository.save(new ServicePolicy(90, SECOND_CHANGE));

        assertThat(inForceAt(SECOND_CHANGE.minusSeconds(1))).isEqualTo(120);
        assertThat(inForceAt(SECOND_CHANGE)).isEqualTo(90);
    }

    @Test
    @Requirement("FM-41")
    void noPolicyIsInForceBeforeTheFirstChange() {
        servicePolicyRepository.save(new ServicePolicy(120, FIRST_CHANGE));

        assertThat(servicePolicyRepository
                .findFirstByValidFromLessThanEqualOrderByValidFromDescIdDesc(
                        FIRST_CHANGE.minusSeconds(1)))
                .isEmpty();
    }

    @Test
    @Requirement("FM-41")
    void laterOfTwoChangesAtTheSameInstantWins() {
        servicePolicyRepository.save(new ServicePolicy(120, FIRST_CHANGE));
        servicePolicyRepository.save(new ServicePolicy(60, FIRST_CHANGE));

        assertThat(inForceAt(FIRST_CHANGE)).isEqualTo(60);
    }

    private int inForceAt(Instant instant) {
        return servicePolicyRepository
                .findFirstByValidFromLessThanEqualOrderByValidFromDescIdDesc(instant)
                .orElseThrow()
                .getMaxTripMinutes();
    }
}
