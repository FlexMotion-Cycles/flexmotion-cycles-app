package pt.ua.tqs.flexmotion_cycles.config;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class AccessibleBookingPropertiesTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final Duration NO_SHOW_WAIT = Duration.ofMinutes(30);

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @Test
    @Requirement("FM-34")
    void bindsThePriceAndTheTimeZoneFromTheConfiguration() {
        AccessibleBookingProperties properties = bind(Map.of(
                "flexmotion.accessible-booking.price", "5.00",
                "flexmotion.accessible-booking.time-zone", "Europe/Lisbon",
                "flexmotion.accessible-booking.no-show-wait", "30m"));

        assertThat(properties.price()).isEqualByComparingTo("5.00");
        assertThat(properties.timeZone()).isEqualTo(LISBON);
    }

    @Test
    @Requirement("FM-37")
    void bindsTheNoShowWaitFromTheConfiguration() {
        AccessibleBookingProperties properties = bind(Map.of(
                "flexmotion.accessible-booking.price", "5.00",
                "flexmotion.accessible-booking.time-zone", "Europe/Lisbon",
                "flexmotion.accessible-booking.no-show-wait", "30m"));

        assertThat(properties.noShowWait()).isEqualTo(NO_SHOW_WAIT);
    }

    @Test
    @Requirement("FM-34")
    void refusesAPriceThatIsNotPositive() {
        assertThat(validator.validate(
                new AccessibleBookingProperties(BigDecimal.ZERO, LISBON, NO_SHOW_WAIT)))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactly("price");
        assertThat(validator.validate(
                new AccessibleBookingProperties(new BigDecimal("0.01"), LISBON, NO_SHOW_WAIT)))
                .isEmpty();
    }

    @Test
    @Requirement("FM-37")
    void refusesANoShowWaitShorterThanOneSecond() {
        BigDecimal price = new BigDecimal("5.00");

        assertThat(validator.validate(
                new AccessibleBookingProperties(price, LISBON, Duration.ZERO)))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactly("noShowWait");
        assertThat(validator.validate(
                new AccessibleBookingProperties(price, LISBON, Duration.ofSeconds(1))))
                .isEmpty();
    }

    @Test
    @Requirement("FM-34")
    void refusesMissingValues() {
        assertThat(validator.validate(new AccessibleBookingProperties(null, null, null)))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactlyInAnyOrder("price", "timeZone", "noShowWait");
    }

    private static AccessibleBookingProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("flexmotion.accessible-booking", AccessibleBookingProperties.class)
                .get();
    }
}