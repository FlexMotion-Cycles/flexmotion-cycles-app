package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import org.mockito.InOrder;
import org.mockito.Mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.config.AccessibleBookingProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccessibleBookingNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccessibleBookingRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountBannedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.EmailNotVerifiedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PassengerDataForbiddenException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentDeclinedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentMethodRequiredException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PendingPaymentException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.StationNotFoundException;

@ExtendWith(MockitoExtension.class)
class AccessibleBookingServiceTest {

    /** Wednesday evening, when Rui books Saturday's ride (scenario C3). */
    private static final Instant NOW = Instant.parse("2026-12-09T20:00:00Z");
    private static final LocalDate SATURDAY = LocalDate.of(2026, 12, 12);
    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final BigDecimal PRICE = new BigDecimal("5.00");
    private static final Duration NO_SHOW_WAIT = Duration.ofMinutes(30);
    private static final int MAX_TRIP_MINUTES = 90;
    /** A shorter maximum trip duration set by the client manager (BR18). */
    private static final int CLIENT_MAX_TRIP_MINUTES = 60;
    private static final LocalTime NINE = LocalTime.of(9, 0);
    private static final LocalTime TEN = LocalTime.of(10, 0);
    private static final LocalTime ELEVEN = LocalTime.of(11, 0);
    private static final LocalTime HALF_PAST_ELEVEN = LocalTime.of(11, 30);
    private static final LocalTime SIX_PM = LocalTime.of(18, 0);
    /** Saturday 10:00 and 11:30 in Lisbon; in December Lisbon is on UTC. */
    private static final Instant SATURDAY_TEN = Instant.parse("2026-12-12T10:00:00Z");
    private static final Instant SATURDAY_HALF_PAST_ELEVEN =
            Instant.parse("2026-12-12T11:30:00Z");
    /** BR21: bookings that still hold the vehicle. */
    private static final Set<BookingStatus> HOLDING =
            Set.of(BookingStatus.CONFIRMED, BookingStatus.IN_PROGRESS);
    private static final String USERNAME = "rui";
    private static final String CODE = "HB-01";
    private static final Long RETURN_HUB_ID = 2L;
    private static final PaymentMethod CARD = new PaymentMethod(USERNAME, "pm_card_visa", "4242");
    private static final Long NEED_ID = 1L;
    private static final PassengerDetails PASSENGER =
            new PassengerDetails(TestPassengers.PASSENGER_NAME, true, Set.of(NEED_ID), null);

    @Mock
    private AccessibleBookingRepository bookingRepository;

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private StationRepository stationRepository;

    @Mock
    private MaintenanceTicketRepository maintenanceTicketRepository;

    @Mock
    private AccountService accountService;

    @Mock
    private PendingPaymentService pendingPayments;

    @Mock
    private AccessibleBookingPaymentService bookingPayments;

    @Mock
    private RulesOfUseService rulesOfUse;

    @Mock
    private SupportNeedService supportNeeds;

    private Station marginal;

    @BeforeEach
    void setUp() {
        marginal = hub("Marginal", NINE, SIX_PM);
        // Until the client manager sets one, the configured maximum applies (BR17, BR18).
        lenient().when(rulesOfUse.maxTripMinutesAt(any())).thenReturn(MAX_TRIP_MINUTES);
        // The passenger's support needs give access to the vehicle unless a test says otherwise.
        lenient().when(supportNeeds.requireAccessTo(any(), any()))
                .thenReturn(Set.of(TestPassengers.needFor(VehicleType.HANDBIKE)));
    }

    private AccessibleBookingService serviceAt(Instant now) {
        return new AccessibleBookingService(bookingRepository, vehicleRepository,
                stationRepository, maintenanceTicketRepository, accountService, pendingPayments,
                bookingPayments, new AccessibleBookingProperties(PRICE, LISBON, NO_SHOW_WAIT),
                rulesOfUse, supportNeeds, Clock.fixed(now, ZoneOffset.UTC));
    }

    private static Station hub(String name, LocalTime technicianFrom, LocalTime technicianTo) {
        return Station.accessible(name, new GeoPoint(40.64, -8.65), 4, true, technicianFrom,
                technicianTo);
    }

    private static Station conventionalStation() {
        return Station.conventional("Central", new GeoPoint(40.64, -8.65), 10, 10.0);
    }

    /** The vehicle to book, docked at {@code station}. */
    private Vehicle vehicleAt(Station station, VehicleType type) {
        Vehicle vehicle = new Vehicle(CODE, type, 95, station);
        when(vehicleRepository.findLockedByCode(CODE)).thenReturn(Optional.of(vehicle));
        return vehicle;
    }

    private void returnHubIs(Station station) {
        when(stationRepository.findById(RETURN_HUB_ID)).thenReturn(Optional.of(station));
    }

    /** A handbike at Marginal, returned at another hub with the same 9:00-18:00 hours. */
    private void handbikeBetweenTwoHubs() {
        vehicleAt(marginal, VehicleType.HANDBIKE);
        returnHubIs(hub("City Park", NINE, SIX_PM));
    }

    private void savedBookingsAreReturned() {
        when(bookingRepository.save(any(AccessibleBooking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private AccessibleBooking book(LocalTime start, LocalTime end) {
        return serviceAt(NOW).book(USERNAME, CODE, RETURN_HUB_ID, SATURDAY, start, end,
                PASSENGER);
    }

    /** A refused booking is neither saved nor charged. */
    private void assertRefused(LocalTime start, LocalTime end) {
        assertThatThrownBy(() -> book(start, end))
                .isInstanceOf(AccessibleBookingRefusedException.class);
        verify(bookingRepository, never()).save(any());
        verify(bookingPayments, never()).chargePrice(any(), any());
    }

    @Test
    @Requirement("FM-34")
    void booksTheVehicleForTheWindowAtTheFixedPrice() {
        when(bookingPayments.requireCard(USERNAME)).thenReturn(CARD);
        Vehicle handbike = vehicleAt(marginal, VehicleType.HANDBIKE);
        returnHubIs(marginal);
        savedBookingsAreReturned();

        AccessibleBooking booking = book(TEN, HALF_PAST_ELEVEN);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.getUsername()).isEqualTo(USERNAME);
        assertThat(booking.getVehicle()).isSameAs(handbike);
        assertThat(booking.getPickupStation()).isSameAs(marginal);
        assertThat(booking.getReturnStation()).isSameAs(marginal);
        assertThat(booking.getStartsAt()).isEqualTo(SATURDAY_TEN);
        assertThat(booking.getEndsAt()).isEqualTo(SATURDAY_HALF_PAST_ELEVEN);
        assertThat(booking.getPrice()).isEqualByComparingTo(PRICE);
        assertThat(booking.getCreatedAt()).isEqualTo(NOW);
        assertThat(handbike.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
        InOrder saveThenCharge = inOrder(bookingRepository, bookingPayments);
        saveThenCharge.verify(bookingRepository).save(booking);
        saveThenCharge.verify(bookingPayments).chargePrice(booking, CARD);
    }

    @Test
    @Requirement("FM-35")
    void booksWithThePassengerAndTheSupportNeedsThatGiveAccess() {
        SupportNeed transfer = TestPassengers.needFor(VehicleType.HANDBIKE);
        when(supportNeeds.requireAccessTo(VehicleType.HANDBIKE, Set.of(NEED_ID)))
                .thenReturn(Set.of(transfer));
        handbikeBetweenTwoHubs();
        savedBookingsAreReturned();

        AccessibleBooking booking = book(TEN, HALF_PAST_ELEVEN);

        assertThat(booking.getPassengerName()).isEqualTo(TestPassengers.PASSENGER_NAME);
        assertThat(booking.usesWheelchair()).isTrue();
        assertThat(booking.getSupportNeeds()).containsExactly(transfer);
    }

    /** BR19: support needs that give no access to the vehicle refuse the whole booking. */
    @Test
    @Requirement("FM-35")
    void aBookingWhoseSupportNeedsAreRefusedIsNeitherSavedNorCharged() {
        when(supportNeeds.requireAccessTo(VehicleType.HANDBIKE, Set.of(NEED_ID)))
                .thenThrow(new AccessibleBookingRefusedException(
                        "None of the support needs gives access to a HANDBIKE"));
        handbikeBetweenTwoHubs();

        assertRefused(TEN, HALF_PAST_ELEVEN);
    }

    /** BR20 table: start 9:00, end 18:00 and 90 minutes are accepted. */
    @ParameterizedTest(name = "{0}-{1} is accepted")
    @CsvSource({"09:00, 10:00", "16:30, 18:00", "10:00, 11:30"})
    @Requirement("FM-34")
    void acceptsABookingAtTheBR20Limits(LocalTime start, LocalTime end) {
        handbikeBetweenTwoHubs();
        savedBookingsAreReturned();

        assertThat(book(start, end).getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    /** BR20 with BR18: with a maximum of 60 minutes set by the client manager, 60 are accepted. */
    @Test
    @Requirement("FM-35")
    void acceptsABookingUpToTheMaximumDurationInForce() {
        when(rulesOfUse.maxTripMinutesAt(NOW)).thenReturn(CLIENT_MAX_TRIP_MINUTES);
        handbikeBetweenTwoHubs();
        savedBookingsAreReturned();

        assertThat(book(TEN, ELEVEN).getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        verify(rulesOfUse).maxTripMinutesAt(NOW);
    }

    /** BR20 with BR18: with a maximum of 60 minutes set by the client manager, 61 are refused. */
    @Test
    @Requirement("FM-35")
    void refusesABookingBeyondTheMaximumDurationInForce() {
        when(rulesOfUse.maxTripMinutesAt(NOW)).thenReturn(CLIENT_MAX_TRIP_MINUTES);
        handbikeBetweenTwoHubs();

        assertRefused(TEN, ELEVEN.plusMinutes(1));
    }

    /** BR20 table: start 8:59, end 18:01 and 91 minutes are refused. */
    @ParameterizedTest(name = "{0}-{1} is refused")
    @CsvSource({"08:59, 10:00", "16:31, 18:01", "10:00, 11:31"})
    @Requirement("FM-34")
    void refusesABookingBeyondTheBR20Limits(LocalTime start, LocalTime end) {
        handbikeBetweenTwoHubs();

        assertRefused(start, end);
    }

    /** The start must be within the pick-up hub's hours, even if the return hub is open. */
    @ParameterizedTest(name = "pick-up hub {0}-{1}, booking {2}-{3} is refused")
    @CsvSource({"10:00, 18:00, 09:30, 10:30", "09:00, 12:00, 12:30, 13:30"})
    @Requirement("FM-34")
    void refusesAStartOutsideThePickUpHubHours(LocalTime technicianFrom,
            LocalTime technicianTo, LocalTime start, LocalTime end) {
        vehicleAt(hub("Marginal", technicianFrom, technicianTo), VehicleType.HANDBIKE);
        returnHubIs(hub("City Park", NINE, SIX_PM));

        assertRefused(start, end);
    }

    /** The end must be within the return hub's hours, even if the pick-up hub is open. */
    @ParameterizedTest(name = "return hub {0}-{1}, booking {2}-{3} is refused")
    @CsvSource({"09:00, 16:00, 15:00, 16:30", "11:00, 18:00, 09:30, 10:30"})
    @Requirement("FM-34")
    void refusesAnEndOutsideTheReturnHubHours(LocalTime technicianFrom,
            LocalTime technicianTo, LocalTime start, LocalTime end) {
        vehicleAt(marginal, VehicleType.HANDBIKE);
        returnHubIs(hub("City Park", technicianFrom, technicianTo));

        assertRefused(start, end);
    }

    @Test
    @Requirement("FM-34")
    void acceptsEachHubWithinItsOwnHours() {
        vehicleAt(hub("Marginal", NINE, LocalTime.NOON), VehicleType.HANDBIKE);
        returnHubIs(hub("City Park", LocalTime.of(11, 0), SIX_PM));
        savedBookingsAreReturned();

        assertThat(book(LocalTime.of(11, 0), LocalTime.NOON).getStatus())
                .isEqualTo(BookingStatus.CONFIRMED);
    }

    /** Times are local to Vale Claro: in summer (UTC+1), 9:00 is 08:00 UTC and is accepted. */
    @Test
    @Requirement("FM-34")
    void convertsLocalTimesWithTheConfiguredTimeZone() {
        handbikeBetweenTwoHubs();
        savedBookingsAreReturned();

        AccessibleBooking booking = serviceAt(NOW).book(USERNAME, CODE, RETURN_HUB_ID,
                LocalDate.of(2027, 7, 10), NINE, TEN, PASSENGER);

        assertThat(booking.getStartsAt()).isEqualTo(Instant.parse("2027-07-10T08:00:00Z"));
        assertThat(booking.getEndsAt()).isEqualTo(Instant.parse("2027-07-10T09:00:00Z"));
    }

    /** On Saturday at 10:00, a booking from 10:00 is refused and one from 10:01 is accepted. */
    @Test
    @Requirement("FM-34")
    void aBookingMustStartInTheFuture() {
        handbikeBetweenTwoHubs();
        savedBookingsAreReturned();
        AccessibleBookingService atTen = serviceAt(Instant.parse("2026-12-12T10:00:00Z"));

        assertThatThrownBy(() -> atTen.book(USERNAME, CODE, RETURN_HUB_ID, SATURDAY, TEN,
                HALF_PAST_ELEVEN, PASSENGER))
                .isInstanceOf(AccessibleBookingRefusedException.class);
        assertThat(atTen.book(USERNAME, CODE, RETURN_HUB_ID, SATURDAY, LocalTime.of(10, 1),
                HALF_PAST_ELEVEN, PASSENGER).getStartsAt())
                .isEqualTo(Instant.parse("2026-12-12T10:01:00Z"));
    }

    @ParameterizedTest(name = "{0}-{1} is refused")
    @CsvSource({"11:00, 11:00", "11:00, 10:30"})
    @Requirement("FM-34")
    void refusesABookingThatDoesNotEndAfterItStarts(LocalTime start, LocalTime end) {
        handbikeBetweenTwoHubs();

        assertRefused(start, end);
    }

    /** BR21: the window is checked against the vehicle's CONFIRMED and IN_PROGRESS bookings. */
    @Test
    @Requirement("FM-34")
    void looksForOverlapsWithTheBookingsThatHoldTheVehicle() {
        Vehicle handbike = vehicleAt(marginal, VehicleType.HANDBIKE);
        returnHubIs(marginal);
        savedBookingsAreReturned();

        book(TEN, HALF_PAST_ELEVEN);

        verify(bookingRepository).existsOverlapping(handbike, HOLDING, SATURDAY_TEN,
                SATURDAY_HALF_PAST_ELEVEN);
    }

    /** BR21: a window that shares time with another booking of the vehicle is refused. */
    @Test
    @Requirement("FM-34")
    void refusesABookingThatOverlapsAnotherOfTheVehicle() {
        Vehicle handbike = vehicleAt(marginal, VehicleType.HANDBIKE);
        returnHubIs(marginal);
        when(bookingRepository.existsOverlapping(handbike, HOLDING, SATURDAY_TEN,
                SATURDAY_HALF_PAST_ELEVEN)).thenReturn(true);

        assertRefused(TEN, HALF_PAST_ELEVEN);
    }

    /** A declined charge refuses the booking; the transaction then rolls back its row. */
    @Test
    @Requirement("FM-34")
    void aDeclinedPaymentRefusesTheBooking() {
        when(bookingPayments.requireCard(USERNAME)).thenReturn(CARD);
        handbikeBetweenTwoHubs();
        savedBookingsAreReturned();
        when(bookingPayments.chargePrice(any(AccessibleBooking.class), eq(CARD)))
                .thenThrow(new PaymentDeclinedException());

        assertThatThrownBy(() -> book(TEN, HALF_PAST_ELEVEN))
                .isInstanceOf(PaymentDeclinedException.class);
    }

    /** BR19: conventional vehicles are never booked through the accessible service. */
    @Test
    @Requirement("FM-34")
    void refusesAConventionalVehicle() {
        vehicleAt(marginal, VehicleType.E_BIKE);

        assertRefused(TEN, HALF_PAST_ELEVEN);
    }

    @ParameterizedTest
    @EnumSource(value = VehicleStatus.class, names = "AVAILABLE", mode = EnumSource.Mode.EXCLUDE)
    @Requirement("FM-34")
    void refusesAVehicleThatIsNotAvailable(VehicleStatus status) {
        Vehicle handbike = vehicleAt(marginal, VehicleType.HANDBIKE);
        ReflectionTestUtils.setField(handbike, "status", status);

        assertRefused(TEN, HALF_PAST_ELEVEN);
    }

    @Test
    @Requirement("FM-34")
    void refusesAVehicleWithAnOpenTicket() {
        Vehicle handbike = vehicleAt(marginal, VehicleType.HANDBIKE);
        when(maintenanceTicketRepository.existsByVehicleAndStatus(handbike, TicketStatus.OPEN))
                .thenReturn(true);

        assertRefused(TEN, HALF_PAST_ELEVEN);
    }

    @Test
    @Requirement("FM-34")
    void anUnknownVehicleIsNotFound() {
        when(vehicleRepository.findLockedByCode(CODE)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> book(TEN, HALF_PAST_ELEVEN))
                .isInstanceOf(VehicleNotFoundException.class);
    }

    @Test
    @Requirement("FM-34")
    void refusesAVehicleThatIsNotAtAnAccessibleHub() {
        vehicleAt(conventionalStation(), VehicleType.HANDBIKE);

        assertRefused(TEN, HALF_PAST_ELEVEN);
    }

    @Test
    @Requirement("FM-34")
    void refusesAVehicleAwayFromAHub() {
        vehicleAt(null, VehicleType.HANDBIKE);

        assertRefused(TEN, HALF_PAST_ELEVEN);
    }

    @Test
    @Requirement("FM-34")
    void refusesAConventionalReturnStation() {
        vehicleAt(marginal, VehicleType.HANDBIKE);
        returnHubIs(conventionalStation());

        assertRefused(TEN, HALF_PAST_ELEVEN);
    }

    @Test
    @Requirement("FM-34")
    void anUnknownReturnStationIsNotFound() {
        vehicleAt(marginal, VehicleType.HANDBIKE);
        when(stationRepository.findById(RETURN_HUB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> book(TEN, HALF_PAST_ELEVEN))
                .isInstanceOf(StationNotFoundException.class);
    }

    @Test
    @Requirement("FM-34")
    void refusesAUserWithAnUnverifiedEmail() {
        doThrow(new EmailNotVerifiedException()).when(accountService)
                .requireVerifiedEmail(USERNAME);

        assertThatThrownBy(() -> book(TEN, HALF_PAST_ELEVEN))
                .isInstanceOf(EmailNotVerifiedException.class);
        verifyNoInteractions(vehicleRepository, bookingRepository);
    }

    @Test
    @Requirement("FM-39")
    void refusesABookingOfABannedAccount() {
        doThrow(new AccountBannedException()).when(accountService).requireNotBanned(USERNAME);

        assertThatThrownBy(() -> book(TEN, HALF_PAST_ELEVEN))
                .isInstanceOf(AccountBannedException.class);
        verifyNoInteractions(vehicleRepository, bookingRepository);
    }

    @Test
    @Requirement("FM-34")
    void refusesAUserWithAPendingPayment() {
        doThrow(new PendingPaymentException()).when(pendingPayments)
                .requireNoPendingPayment(USERNAME);

        assertThatThrownBy(() -> book(TEN, HALF_PAST_ELEVEN))
                .isInstanceOf(PendingPaymentException.class);
        verifyNoInteractions(vehicleRepository, bookingRepository);
    }

    @Test
    @Requirement("FM-34")
    void refusesAUserWithoutALinkedCard() {
        when(bookingPayments.requireCard(USERNAME))
                .thenThrow(new PaymentMethodRequiredException());

        assertThatThrownBy(() -> book(TEN, HALF_PAST_ELEVEN))
                .isInstanceOf(PaymentMethodRequiredException.class);
        verifyNoInteractions(vehicleRepository, bookingRepository);
    }

    @Test
    @Requirement("FM-34")
    void findsABookingOfItsOwner() {
        AccessibleBooking booking = new AccessibleBooking(USERNAME,
                new Vehicle(CODE, VehicleType.HANDBIKE, 95, marginal), marginal, marginal,
                SATURDAY_TEN, SATURDAY_HALF_PAST_ELEVEN, PRICE, NOW,
                TestPassengers.passengerFor(VehicleType.HANDBIKE));
        when(bookingRepository.findByIdAndUsername(7L, USERNAME)).thenReturn(Optional.of(booking));

        assertThat(serviceAt(NOW).findBooking(USERNAME, 7L)).isSameAs(booking);
    }

    @Test
    @Requirement("FM-34")
    void aBookingOfAnotherUserIsNotFound() {
        when(bookingRepository.findByIdAndUsername(7L, USERNAME)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> serviceAt(NOW).findBooking(USERNAME, 7L))
                .isInstanceOf(AccessibleBookingNotFoundException.class)
                .hasMessage("Accessible booking 7 not found");
    }

    private AccessibleBooking bookingAtMarginalStaffedBy(String technicianEmail) {
        User technician = new User("Bruno Lopes", technicianEmail, "hash",
                LocalDate.of(1994, 3, 2));
        technician.changeRole(Role.OPERATOR);
        marginal.addTechnician(technician);
        AccessibleBooking booking = new AccessibleBooking(USERNAME,
                new Vehicle(CODE, VehicleType.HANDBIKE, 95, marginal), marginal, marginal,
                SATURDAY_TEN, SATURDAY_HALF_PAST_ELEVEN, PRICE, NOW,
                TestPassengers.passengerFor(VehicleType.HANDBIKE));
        when(bookingRepository.findWithPassengerById(7L)).thenReturn(Optional.of(booking));
        return booking;
    }

    @Test
    @Requirement("FM-35")
    void aTechnicianOfTheBookingsHubSeesItsPassenger() {
        AccessibleBooking booking = bookingAtMarginalStaffedBy("bruno@valeclaro.test");

        assertThat(serviceAt(NOW).findForTechnician("bruno@valeclaro.test", 7L))
                .isSameAs(booking);
    }

    @Test
    @Requirement("FM-35")
    void anotherOperatorCannotSeeThePassenger() {
        bookingAtMarginalStaffedBy("bruno@valeclaro.test");
        AccessibleBookingService service = serviceAt(NOW);

        assertThatThrownBy(() -> service.findForTechnician("sofia@valeclaro.test", 7L))
                .isInstanceOf(PassengerDataForbiddenException.class);
    }

    @Test
    @Requirement("FM-35")
    void anUnknownBookingIsNotFoundForATechnician() {
        when(bookingRepository.findWithPassengerById(7L)).thenReturn(Optional.empty());
        AccessibleBookingService service = serviceAt(NOW);

        assertThatThrownBy(() -> service.findForTechnician("bruno@valeclaro.test", 7L))
                .isInstanceOf(AccessibleBookingNotFoundException.class);
    }
}
