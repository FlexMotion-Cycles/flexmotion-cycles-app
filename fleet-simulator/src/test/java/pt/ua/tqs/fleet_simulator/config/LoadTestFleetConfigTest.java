package pt.ua.tqs.fleet_simulator.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.io.IOException;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import pt.ua.tqs.fleet_simulator.config.SimulatorProperties.VehicleSeed;

/**
 * Fleet of the "loadtest" profile (FM-793): the e-bikes LT-0451 to LT-0500, at the stations
 * where the backend's load test seeder docks them.
 */
class LoadTestFleetConfigTest {

    private static final String LOADTEST_CONFIG = "application-loadtest.yml";
    private static final int FIRST_SLOT = 451;
    private static final int LAST_SLOT = 650;
    private static final int FULL_BATTERY = 100;

    private static List<VehicleSeed> fleet;

    @BeforeAll
    static void loadFleet() throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load(LOADTEST_CONFIG, new ClassPathResource(LOADTEST_CONFIG));
        fleet = new Binder(ConfigurationPropertySources.from(sources))
                .bind("simulator", SimulatorProperties.class)
                .get()
                .fleet();
    }

    @Test
    @Requirement("FM-1559")
    void simulatesTheLoadTestEbikesInOrder() {
        assertThat(fleet)
                .extracting(VehicleSeed::code)
                .containsExactlyElementsOf(IntStream.rangeClosed(FIRST_SLOT, LAST_SLOT)
                        .mapToObj("LT-%04d"::formatted)
                        .toList());
    }

    @Test
    void everyEbikeStartsFullyCharged() {
        assertThat(fleet).extracting(VehicleSeed::batteryPercent).containsOnly(FULL_BATTERY);
    }

    @Test
    @Requirement("FM-1559")
    void ebikesStandAtTheStationsTheSeederDocksThemAt() {
        // The seeder docks e-bike n at station (n - 1) % 20, on a grid of 5 columns.
        assertThat(fleet)
                .extracting(VehicleSeed::code, VehicleSeed::latitude, VehicleSeed::longitude)
                .contains(
                        tuple("LT-0451", 40.6400, -8.6650),
                        tuple("LT-0460", 40.6450, -8.6450),
                        tuple("LT-0461", 40.6300, -8.6650),
                        tuple("LT-0500", 40.6450, -8.6450),
                        tuple("LT-0501", 40.6300, -8.6650),
                        tuple("LT-0650", 40.6350, -8.6450));
    }
}
