package pt.ua.tqs.flexmotion_cycles.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.Map;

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
        Binder binder = new Binder(new MapConfigurationPropertySource(Map.of(
                "flexmotion.accessible-booking.price", "5.00",
                "flexmotion.accessible-booking.time-zone", "Europe/Lisbon")));

        AccessibleBookingProperties properties = binder
                .bind("flexmotion.accessible-booking", AccessibleBookingProperties.class)
                .get();

        assertThat(properties.price()).isEqualByComparingTo("5.00");
        assertThat(properties.timeZone()).isEqualTo(LISBON);
    }

    @Test
    @Requirement("FM-34")
    void refusesAPriceThatIsNotPositive() {
        assertThat(validator.validate(new AccessibleBookingProperties(BigDecimal.ZERO, LISBON)))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactly("price");
        assertThat(validator.validate(
                new AccessibleBookingProperties(new BigDecimal("0.01"), LISBON)))
                .isEmpty();
    }

    @Test
    @Requirement("FM-34")
    void refusesMissingValues() {
        assertThat(validator.validate(new AccessibleBookingProperties(null, null)))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactlyInAnyOrder("price", "timeZone");
    }
}
