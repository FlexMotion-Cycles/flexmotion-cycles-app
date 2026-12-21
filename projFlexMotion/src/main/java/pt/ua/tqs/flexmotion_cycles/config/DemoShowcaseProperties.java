package pt.ua.tqs.flexmotion_cycles.config;

import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Presentation day of the demo ("flexmotion.demo.showcase.*"), in the accessible bookings'
 * time zone. Its accessible bookings start at times spread evenly from the first to the last
 * start, both included; the activity in progress (active trips, open tickets) is created at
 * {@code liveAt}, so it looks recent during the presentation.
 *
 * @param day the presentation day
 * @param firstBookingStart start of the first booking
 * @param lastBookingStart start of the last booking
 * @param bookings how many bookings to create; at least two, one at each end
 * @param liveAt when, on that day, the activity in progress is created
 */
@Profile(DemoProperties.PROFILE)
@Validated
@ConfigurationProperties("flexmotion.demo.showcase")
public record DemoShowcaseProperties(
        @NotNull LocalDate day,
        @NotNull LocalTime firstBookingStart,
        @NotNull LocalTime lastBookingStart,
        @Min(2) int bookings,
        @NotNull LocalTime liveAt) {
}