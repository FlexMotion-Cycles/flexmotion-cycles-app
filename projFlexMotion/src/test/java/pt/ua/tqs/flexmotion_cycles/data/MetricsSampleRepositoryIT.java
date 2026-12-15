package pt.ua.tqs.flexmotion_cycles.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.domain.MetricsSample;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MetricsSampleRepositoryIT {

    private static final Instant START = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant END = Instant.parse("2026-12-02T00:00:00Z");

    private final MetricsSampleRepository metricsSampleRepository;
    private final TestEntityManager entityManager;

    @Autowired
    MetricsSampleRepositoryIT(MetricsSampleRepository metricsSampleRepository,
            TestEntityManager entityManager) {
        this.metricsSampleRepository = metricsSampleRepository;
        this.entityManager = entityManager;
    }

    @Test
    @Requirement("FM-42")
    void sumsTheSamplesRecordedInThePeriodWithTheHighestLag() {
        entityManager.persist(new MetricsSample(START, 100, 1, 15000, 10, 20000, 3000));
        entityManager.persist(new MetricsSample(END.minusSeconds(60), 50, 0, 5000, 5, 5000, 1500));
        entityManager.persist(new MetricsSample(END, 999, 999, 999, 999, 999, 9999));
        entityManager.persist(new MetricsSample(START.minusSeconds(60), 999, 999, 999, 999, 999,
                9999));
        entityManager.flush();

        assertThat(metricsSampleRepository.totalsBetween(START, END))
                .isEqualTo(new MetricsTotals(150L, 1L, 20000L, 15L, 25000L, 3000L));
    }

    @Test
    @Requirement("FM-42")
    void aPeriodWithoutSamplesHasZeroTotals() {
        assertThat(metricsSampleRepository.totalsBetween(START, END))
                .isEqualTo(new MetricsTotals(0L, 0L, 0L, 0L, 0L, 0L));
    }
}
