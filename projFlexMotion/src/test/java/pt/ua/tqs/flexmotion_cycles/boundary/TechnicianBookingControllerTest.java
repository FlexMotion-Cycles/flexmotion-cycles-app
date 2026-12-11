package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.hamcrest.Matchers.contains;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Passenger;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.AccessibleBookingService;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PassengerDataForbiddenException;

@WebMvcTest(TechnicianBookingController.class)
@Import(SecurityConfig.class)
class TechnicianBookingControllerTest {

    private static final String BOOKING_URL = "/api/operator/accessible-bookings/7";
    private static final String MARTA = "marta@valeclaro.test";
    private static final String NOTE = "Little strength in his left arm";

    private final MockMvc mockMvc;

    @MockitoBean
    private AccessibleBookingService bookingService;

    @Autowired
    TechnicianBookingControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    private static AccessibleBooking helenasBooking() {
        Station cityPark = Station.accessible("City Park", new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        SupportNeed ownWheelchair = new SupportNeed("Rides in their own wheelchair",
                Set.of(VehicleType.WHEELCHAIR_BIKE));
        Passenger antonio = new Passenger(TestPassengers.PASSENGER_NAME, true, Set.of(
                ownWheelchair, TestPassengers.needFor(VehicleType.WHEELCHAIR_BIKE)), NOTE);
        AccessibleBooking booking = new AccessibleBooking("helena",
                new Vehicle("WB-03", VehicleType.WHEELCHAIR_BIKE, 95, cityPark), cityPark,
                cityPark, Instant.parse("2026-12-12T15:00:00Z"),
                Instant.parse("2026-12-12T16:30:00Z"), new BigDecimal("5.00"),
                Instant.parse("2026-12-10T20:00:00Z"), antonio);
        ReflectionTestUtils.setField(booking, "id", 7L);
        return booking;
    }

    @Test
    @WithMockUser(username = MARTA, roles = "OPERATOR")
    @Requirement("FM-35")
    void showsThePassengerDataToAHubTechnician() throws Exception {
        when(bookingService.findForTechnician(MARTA, 7L)).thenReturn(helenasBooking());

        mockMvc.perform(get(BOOKING_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.booking.id").value(7))
                .andExpect(jsonPath("$.booking.passengerName")
                        .value(TestPassengers.PASSENGER_NAME))
                .andExpect(jsonPath("$.usesWheelchair").value(true))
                .andExpect(jsonPath("$.supportNeeds").value(contains(
                        "Rides in their own wheelchair",
                        "Test support need for WHEELCHAIR_BIKE")))
                .andExpect(jsonPath("$.notes").value(NOTE));
    }

    @Test
    @WithMockUser(username = "sofia@valeclaro.test", roles = "OPERATOR")
    @Requirement("FM-35")
    void anotherOperatorIsForbidden() throws Exception {
        when(bookingService.findForTechnician("sofia@valeclaro.test", 7L))
                .thenThrow(new PassengerDataForbiddenException(7L));

        mockMvc.perform(get(BOOKING_URL)).andExpect(status().isForbidden());
    }
}
