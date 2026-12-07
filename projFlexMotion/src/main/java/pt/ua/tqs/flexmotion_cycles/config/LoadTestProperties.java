package pt.ua.tqs.flexmotion_cycles.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

/**
 * Size of the synthetic data of the k6 load tests (FM-793), bound only in the "loadtest"
 * profile. Each rider gets one e-bike, so riders is also the number of vehicles.
 *
 * @param stations conventional stations to create
 * @param dockCapacity docks of each station
 * @param riders riders, and vehicles, in the pool
 * @param password password of every rider, from the environment
 */
@Profile(LoadTestProperties.PROFILE)
@Validated
@ConfigurationProperties("flexmotion.loadtest")
public record LoadTestProperties(
        @Positive int stations,
        @Positive int dockCapacity,
        @Positive int riders,
        @NotBlank String password) {

    public static final String PROFILE = "loadtest";
}
