package pt.ua.tqs.flexmotion_cycles.boundary;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.AccessibleBookingService;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccessibleBookingNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccessibleBookingRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentDeclinedException;

/** HTTP rules of the booking API: status codes, validation and the response body. */
@WebMvcTest(AccessibleBookingController.class)
@Import(SecurityConfig.class)
class AccessibleBookingControllerTest {

    private static final String BOOKINGS_URL = "/api/accessible-bookings";
    private static final String USERNAME = "rui";
    private static final String CODE = "HB-01";
    private static final Long RETURN_HUB_ID = 2L;
    private static final LocalDate SATURDAY = LocalDate.of(2026, 12, 12);
    private static final LocalTime TEN = LocalTime.of(10, 0);
    private static final LocalTime HALF_PAST_ELEVEN = LocalTime.of(11, 30);
    private static final Map<String, Object> VALID_REQUEST = Map.of(
            "vehicleCode", CODE,
            "returnStationId", RETURN_HUB_ID,
            "day", "2026-12-12",
            "start", "10:00",
            "end", "11:30");

    private final MockMvc mockMvc;

    @MockitoBean
    private AccessibleBookingService bookingService;

    @Autowired
    AccessibleBookingControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    @WithMockUser(username = USERNAME, roles = "END_USER")
    @Requirement("FM-34")
    void booksTheVehicleAndReturnsTheBookingWithItsPrice() throws Exception {
        when(bookingService.book(USERNAME, CODE, RETURN_HUB_ID, SATURDAY, TEN, HALF_PAST_ELEVEN))
                .thenReturn(booking());

        book(VALID_REQUEST)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.vehicleCode").value(CODE))
                .andExpect(jsonPath("$.vehicleType").value("HANDBIKE"))
                .andExpect(jsonPath("$.pickupHub").value("Marginal"))
                .andExpect(jsonPath("$.returnHub").value("City Park"))
                .andExpect(jsonPath("$.startsAt").value("2026-12-12T10:00:00Z"))
                .andExpect(jsonPath("$.endsAt").value("2026-12-12T11:30:00Z"))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.price").value(5.0));
    }

    /** Bean Validation: every field is required; the service is never called. */
    @ParameterizedTest(name = "a request without {0} is refused")
    @ValueSource(strings = {"vehicleCode", "returnStationId", "day", "start", "end"})
    @WithMockUser(username = USERNAME, roles = "END_USER")
    @Requirement("FM-34")
    void refusesARequestWithoutAField(String missing) throws Exception {
        Map<String, Object> request = new HashMap<>(VALID_REQUEST);
        request.remove(missing);

        book(request).andExpect(status().isBadRequest());
        verifyNoInteractions(bookingService);
    }

    @Test
    @WithMockUser(username = USERNAME, roles = "END_USER")
    @Requirement("FM-34")
    void aRefusedBookingIsAConflict() throws Exception {
        when(bookingService.book(USERNAME, CODE, RETURN_HUB_ID, SATURDAY, TEN, HALF_PAST_ELEVEN))
                .thenThrow(new AccessibleBookingRefusedException(
                        "Vehicle HB-01 is already booked at that time"));

        book(VALID_REQUEST)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail")
                        .value("Vehicle HB-01 is already booked at that time"));
    }

    @Test
    @WithMockUser(username = USERNAME, roles = "END_USER")
    @Requirement("FM-34")
    void aDeclinedPaymentIsPaymentRequired() throws Exception {
        when(bookingService.book(USERNAME, CODE, RETURN_HUB_ID, SATURDAY, TEN, HALF_PAST_ELEVEN))
                .thenThrow(new PaymentDeclinedException());

        book(VALID_REQUEST).andExpect(status().isPaymentRequired());
    }

    @Test
    @WithMockUser(username = USERNAME, roles = "END_USER")
    @Requirement("FM-34")
    void aBookingOfAnotherUserIsNotFound() throws Exception {
        when(bookingService.findBooking(USERNAME, 7L))
                .thenThrow(new AccessibleBookingNotFoundException(7L));

        mockMvc.perform(get(BOOKINGS_URL + "/7"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Accessible booking 7 not found"));
    }

    private ResultActions book(Map<String, Object> request) throws Exception {
        return mockMvc.perform(post(BOOKINGS_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(request)));
    }

    private static String json(Map<String, Object> fields) {
        return fields.entrySet().stream()
                .map(field -> "\"" + field.getKey() + "\": " + jsonValue(field.getValue()))
                .collect(Collectors.joining(", ", "{", "}"));
    }

    private static String jsonValue(Object value) {
        return value instanceof String ? "\"" + value + "\"" : String.valueOf(value);
    }

    private static AccessibleBooking booking() {
        Station marginal = hub("Marginal");
        AccessibleBooking booking = new AccessibleBooking(USERNAME,
                new Vehicle(CODE, VehicleType.HANDBIKE, 95, marginal), marginal, hub("City Park"),
                Instant.parse("2026-12-12T10:00:00Z"), Instant.parse("2026-12-12T11:30:00Z"),
                new BigDecimal("5.00"), Instant.parse("2026-12-09T20:00:00Z"));
        ReflectionTestUtils.setField(booking, "id", 7L);
        return booking;
    }

    private static Station hub(String name) {
        return Station.accessible(name, new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
    }
}
