package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

import static org.hamcrest.Matchers.contains;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.config.SecurityConfig;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.ReturnCondition;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.HubAgendaEntry;
import pt.ua.tqs.flexmotion_cycles.services.HubAgendaEntry.Kind;
import pt.ua.tqs.flexmotion_cycles.services.HubOperationsService;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccessibleBookingNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.HubOperationForbiddenException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.HubOperationRefusedException;

@WebMvcTest(HubOperationsController.class)
@Import(SecurityConfig.class)
class HubOperationsControllerTest {

    private static final String AGENDA_URL = "/api/operator/hub/agenda";
    private static final String START_URL = "/api/operator/hub/bookings/7/start";
    private static final String RETURN_URL = "/api/operator/hub/bookings/7/return";
    private static final String NO_SHOW_URL = "/api/operator/hub/bookings/7/no-show";
    private static final String BRUNO = "bruno@valeclaro.test";
    private static final long BOOKING_ID = 7L;
    private static final Instant TEN = Instant.parse("2026-12-14T10:00:00Z");
    private static final Instant ELEVEN = Instant.parse("2026-12-14T11:00:00Z");

    private final MockMvc mockMvc;

    @MockitoBean
    private HubOperationsService hubOperations;

    @Autowired
    HubOperationsControllerTest(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    /** Rui's handbike booking today 10:00-11:00 from Riverside, returned at Harbour. */
    private static AccessibleBooking ruisBooking() {
        Station riverside = hub("Riverside Hub");
        AccessibleBooking booking = new AccessibleBooking("rui",
                new Vehicle("HB-01", VehicleType.HANDBIKE, 80, riverside), riverside,
                hub("Harbour Hub"), TEN, ELEVEN, new BigDecimal("5.00"),
                Instant.parse("2026-12-10T20:00:00Z"),
                TestPassengers.passengerFor(VehicleType.HANDBIKE));
        ReflectionTestUtils.setField(booking, "id", BOOKING_ID);
        return booking;
    }

    private static Station hub(String name) {
        return Station.accessible(name, new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
    }

    private ResultActions returnWith(String body) throws Exception {
        return mockMvc.perform(post(RETURN_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    @Test
    @WithMockUser(username = BRUNO, roles = "OPERATOR")
    @Requirement("FM-36")
    void theAgendaShowsEachBookingWithTheBatteryAndTheSupportNeeds() throws Exception {
        AccessibleBooking pickUp = ruisBooking();
        when(hubOperations.agendaFor(BRUNO)).thenReturn(
                List.of(new HubAgendaEntry(Kind.PICK_UP, TEN, pickUp, false)));

        mockMvc.perform(get(AGENDA_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].kind").value("PICK_UP"))
                .andExpect(jsonPath("$[0].time").value("2026-12-14T10:00:00Z"))
                .andExpect(jsonPath("$[0].overdue").value(false))
                .andExpect(jsonPath("$[0].booking.id").value(7))
                .andExpect(jsonPath("$[0].booking.vehicleCode").value("HB-01"))
                .andExpect(jsonPath("$[0].booking.batteryLevel").value(80))
                .andExpect(jsonPath("$[0].booking.lowBattery").value(false))
                .andExpect(jsonPath("$[0].booking.pickupHub").value("Riverside Hub"))
                .andExpect(jsonPath("$[0].booking.returnHub").value("Harbour Hub"))
                .andExpect(jsonPath("$[0].booking.passengerName")
                        .value(TestPassengers.PASSENGER_NAME))
                .andExpect(jsonPath("$[0].booking.usesWheelchair").value(true))
                .andExpect(jsonPath("$[0].booking.supportNeeds")
                        .value(contains("Test support need for HANDBIKE")));
    }

    @Test
    @WithMockUser(username = "ines@valeclaro.test", roles = "END_USER")
    @Requirement("FM-36")
    void anEndUserCannotSeeTheAgenda() throws Exception {
        mockMvc.perform(get(AGENDA_URL)).andExpect(status().isForbidden());
    }

    @Test
    @Requirement("FM-36")
    void theAgendaNeedsALogin() throws Exception {
        mockMvc.perform(get(AGENDA_URL)).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = BRUNO, roles = "OPERATOR")
    @Requirement("FM-36")
    void startingABookingAnswersWithTheBookingInProgress() throws Exception {
        AccessibleBooking booking = ruisBooking();
        booking.start(TEN);
        when(hubOperations.start(BRUNO, BOOKING_ID)).thenReturn(booking);

        mockMvc.perform(post(START_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.startedAt").value("2026-12-14T10:00:00Z"));
    }

    @Test
    @WithMockUser(username = "marta@valeclaro.test", roles = "OPERATOR")
    @Requirement("FM-36")
    void aTechnicianOfAnotherHubIsForbidden() throws Exception {
        when(hubOperations.start("marta@valeclaro.test", BOOKING_ID))
                .thenThrow(new HubOperationForbiddenException(BOOKING_ID, "Riverside Hub"));

        mockMvc.perform(post(START_URL))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(
                        "Only the technicians of Riverside Hub can record this for booking 7"));
    }

    @Test
    @WithMockUser(username = BRUNO, roles = "OPERATOR")
    @Requirement("FM-36")
    void aBookingOfAnotherDayIsAConflict() throws Exception {
        when(hubOperations.start(BRUNO, BOOKING_ID)).thenThrow(new HubOperationRefusedException(
                "Booking 7 is for 2026-12-15, not today"));

        mockMvc.perform(post(START_URL))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Booking 7 is for 2026-12-15, not today"));
    }

    @Test
    @WithMockUser(username = BRUNO, roles = "OPERATOR")
    @Requirement("FM-36")
    void anUnknownBookingIsNotFound() throws Exception {
        when(hubOperations.start(BRUNO, BOOKING_ID))
                .thenThrow(new AccessibleBookingNotFoundException(BOOKING_ID));

        mockMvc.perform(post(START_URL)).andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(username = BRUNO, roles = "OPERATOR")
    @Requirement("FM-36")
    void recordingAFaultyReturnPassesTheConditionAndTheNote() throws Exception {
        AccessibleBooking booking = ruisBooking();
        booking.start(TEN);
        booking.complete(ELEVEN.plusSeconds(60), ReturnCondition.FAULTY);
        when(hubOperations.recordReturn(BRUNO, BOOKING_ID, ReturnCondition.FAULTY,
                "Brake cable loose")).thenReturn(booking);

        returnWith("{\"condition\": \"FAULTY\", \"note\": \"Brake cable loose\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.returnedAt").value("2026-12-14T11:01:00Z"))
                .andExpect(jsonPath("$.returnCondition").value("FAULTY"))
                .andExpect(jsonPath("$.late").value(true));
    }

    @Test
    @WithMockUser(username = BRUNO, roles = "OPERATOR")
    @Requirement("FM-36")
    void aReturnWithoutAConditionIsABadRequest() throws Exception {
        returnWith("{\"note\": \"Brake cable loose\"}").andExpect(status().isBadRequest());

        verify(hubOperations, never()).recordReturn(anyString(), anyLong(), any(), any());
    }

    /** The note goes into the ticket's description: 200 characters accepted, 201 refused. */
    @Test
    @WithMockUser(username = BRUNO, roles = "OPERATOR")
    @Requirement("FM-36")
    void aNoteLongerThanTheTicketAllowsIsABadRequest() throws Exception {
        String longest = "x".repeat(HubReturnRequest.MAX_NOTE_LENGTH);
        AccessibleBooking booking = ruisBooking();
        booking.start(TEN);
        booking.complete(ELEVEN, ReturnCondition.FAULTY);
        when(hubOperations.recordReturn(BRUNO, BOOKING_ID, ReturnCondition.FAULTY, longest))
                .thenReturn(booking);

        returnWith("{\"condition\": \"FAULTY\", \"note\": \"" + longest + "\"}")
                .andExpect(status().isOk());
        returnWith("{\"condition\": \"FAULTY\", \"note\": \"" + longest + "x\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    @WithMockUser(username = BRUNO, roles = "OPERATOR")
    @Requirement("FM-36")
    void aReturnOfABookingNotInProgressIsAConflict() throws Exception {
        when(hubOperations.recordReturn(BRUNO, BOOKING_ID, ReturnCondition.OK, null))
                .thenThrow(new HubOperationRefusedException(
                        "Booking 7 is CONFIRMED, not IN_PROGRESS"));

        returnWith("{\"condition\": \"OK\"}").andExpect(status().isConflict());
    }
    
    @Test
    @WithMockUser(username = BRUNO, roles = "OPERATOR")
    @Requirement("FM-37")
    void markingANoShowAnswersWithTheBookingAsNoShow() throws Exception {
        AccessibleBooking booking = ruisBooking();
        booking.markNoShow();
        when(hubOperations.markNoShow(BRUNO, BOOKING_ID)).thenReturn(booking);

        mockMvc.perform(post(NO_SHOW_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.status").value("NO_SHOW"))
                .andExpect(jsonPath("$.startedAt").doesNotExist());
    }

    @Test
    @WithMockUser(username = BRUNO, roles = "OPERATOR")
    @Requirement("FM-37")
    void aNoShowBeforeTheWaitIsAConflict() throws Exception {
        when(hubOperations.markNoShow(BRUNO, BOOKING_ID)).thenThrow(
                new HubOperationRefusedException("Booking 7 can be marked as no-show from 10:30"));

        mockMvc.perform(post(NO_SHOW_URL))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail")
                        .value("Booking 7 can be marked as no-show from 10:30"));
    }

    @Test
    @WithMockUser(username = "marta@valeclaro.test", roles = "OPERATOR")
    @Requirement("FM-37")
    void aTechnicianOfAnotherHubCannotMarkANoShow() throws Exception {
        when(hubOperations.markNoShow("marta@valeclaro.test", BOOKING_ID))
                .thenThrow(new HubOperationForbiddenException(BOOKING_ID, "Riverside Hub"));

        mockMvc.perform(post(NO_SHOW_URL)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "ines@valeclaro.test", roles = "END_USER")
    @Requirement("FM-37")
    void anEndUserCannotMarkANoShow() throws Exception {
        mockMvc.perform(post(NO_SHOW_URL)).andExpect(status().isForbidden());

        verify(hubOperations, never()).markNoShow(anyString(), anyLong());
    }
}