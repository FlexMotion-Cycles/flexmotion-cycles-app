package pt.ua.tqs.flexmotion_cycles.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Set;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;
import pt.ua.tqs.flexmotion_cycles.domain.BookingStatus;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Passenger;
import pt.ua.tqs.flexmotion_cycles.domain.Payment;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentMethod;
import pt.ua.tqs.flexmotion_cycles.domain.PaymentType;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class AccessibleBookingRepositoryIT {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 12);
    private static final LocalTime TEN = LocalTime.of(10, 0);
    private static final LocalTime HALF_PAST_ELEVEN = LocalTime.of(11, 30);
    private static final Instant CREATED_AT = Instant.parse("2026-12-09T20:00:00Z");
    private static final BigDecimal PRICE = new BigDecimal("5.00");
    private static final String OWNER = "rui";
    private static final String OTHER_USER = "helena";
    private static final Set<BookingStatus> HOLDING =
            EnumSet.of(BookingStatus.CONFIRMED, BookingStatus.IN_PROGRESS);
    private static final Set<BookingStatus> NOT_USES =
            EnumSet.of(BookingStatus.CANCELLED, BookingStatus.NO_SHOW);

    private final AccessibleBookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final TestEntityManager entityManager;

    private Station marginal;
    private Station cityPark;
    private Vehicle handbike;
    private Vehicle otherHandbike;
    private SupportNeed transfer;

    @Autowired
    AccessibleBookingRepositoryIT(AccessibleBookingRepository bookingRepository,
            PaymentRepository paymentRepository, TestEntityManager entityManager) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.entityManager = entityManager;
    }

    @BeforeEach
    void setUp() {
        marginal = entityManager.persist(hub("Marginal"));
        cityPark = entityManager.persist(hub("City Park"));
        handbike = entityManager.persist(new Vehicle("HB-01", VehicleType.HANDBIKE, 95, marginal));
        otherHandbike =
                entityManager.persist(new Vehicle("HB-02", VehicleType.HANDBIKE, 95, marginal));
        transfer = entityManager.persist(TestPassengers.needFor(VehicleType.HANDBIKE));
    }

    private static Station hub(String name) {
        return Station.accessible(name, new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
    }

    /** The repository works with instants only; local times are converted by the service. */
    private static Instant at(LocalTime time) {
        return DAY.atTime(time).toInstant(ZoneOffset.UTC);
    }

    private AccessibleBooking bookingOf(String username, Vehicle vehicle, LocalTime start,
            LocalTime end) {
        return new AccessibleBooking(username, vehicle, marginal, cityPark, at(start), at(end),
                PRICE, CREATED_AT, TestPassengers.passengerWith(transfer));
    }

    @Test
    @Requirement("FM-35")
    void savesThePassengerAndTheSupportNeedsOfABooking() {
        SupportNeed ownWheelchair = entityManager.persist(
                new SupportNeed("Rides in their own wheelchair", Set.of(VehicleType.HANDBIKE)));
        Long id = entityManager.persistAndGetId(new AccessibleBooking(OWNER, handbike, marginal,
                cityPark, at(TEN), at(HALF_PAST_ELEVEN), PRICE, CREATED_AT,
                new Passenger(TestPassengers.PASSENGER_NAME, true, Set.of(transfer, ownWheelchair),
                        "Little strength in his left arm")), Long.class);
        entityManager.flush();
        entityManager.clear();

        AccessibleBooking found = bookingRepository.findById(id).orElseThrow();

        assertThat(found.getPassengerName()).isEqualTo(TestPassengers.PASSENGER_NAME);
        assertThat(found.usesWheelchair()).isTrue();
        assertThat(found.getNotes()).isEqualTo("Little strength in his left arm");
        assertThat(found.getSupportNeeds()).extracting(SupportNeed::getName)
                .containsExactlyInAnyOrder(transfer.getName(), "Rides in their own wheelchair");
    }

    @Test
    @Requirement("FM-34")
    void savesABookingWithItsWindowStationsAndPrice() {
        Long id = entityManager.persistAndGetId(
                bookingOf(OWNER, handbike, TEN, HALF_PAST_ELEVEN), Long.class);
        entityManager.flush();
        entityManager.clear();

        AccessibleBooking found = bookingRepository.findById(id).orElseThrow();

        assertThat(found.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(found.getUsername()).isEqualTo(OWNER);
        assertThat(found.getStartsAt()).isEqualTo(at(TEN));
        assertThat(found.getEndsAt()).isEqualTo(at(HALF_PAST_ELEVEN));
        assertThat(found.getPickupStation().getName()).isEqualTo("Marginal");
        assertThat(found.getReturnStation().getName()).isEqualTo("City Park");
        assertThat(found.getPrice()).isEqualTo(PRICE);
        assertThat(found.getCreatedAt()).isEqualTo(CREATED_AT);
    }

    /** BR21 table: after 10:00-12:00, 12:00-14:00 is accepted and 11:59-13:00 is refused. */
    @ParameterizedTest(name = "{0}-{1} overlaps 10:00-12:00: {2}")
    @CsvSource({
            "12:00, 14:00, false",
            "11:59, 13:00, true",
            "08:00, 10:00, false",
            "08:00, 10:01, true"})
    @Requirement("FM-34")
    void findsAnOverlappingBookingOfTheVehicle(LocalTime start, LocalTime end,
            boolean overlaps) {
        entityManager.persist(bookingOf(OWNER, handbike, TEN, LocalTime.NOON));
        entityManager.flush();

        assertThat(bookingRepository.existsOverlapping(handbike, HOLDING, at(start), at(end)))
                .isEqualTo(overlaps);
    }

    @Test
    @Requirement("FM-34")
    void bookingsOfAnotherVehicleDoNotOverlap() {
        entityManager.persist(bookingOf(OWNER, otherHandbike, TEN, LocalTime.NOON));
        entityManager.flush();

        assertThat(bookingRepository.existsOverlapping(handbike, HOLDING, at(TEN),
                at(LocalTime.NOON))).isFalse();
    }

    @Test
    @Requirement("FM-34")
    void onlyBookingsInTheGivenStatusesOverlap() {
        entityManager.persist(bookingOf(OWNER, handbike, TEN, LocalTime.NOON));
        entityManager.flush();

        assertThat(bookingRepository.existsOverlapping(handbike,
                EnumSet.of(BookingStatus.IN_PROGRESS), at(TEN), at(LocalTime.NOON))).isFalse();
    }

    /** BR23 applies to the vehicle's confirmed bookings that end after now (09:00), earliest first. */
    @Test
    @Requirement("FM-24")
    void findsTheConfirmedBookingsOfAVehicleThatHaveNotEndedEarliestFirst() {
        entityManager.persist(bookingOf(OWNER, handbike, LocalTime.of(14, 0), LocalTime.of(15, 0)));
        entityManager.persist(bookingOf(OWNER, handbike, TEN, HALF_PAST_ELEVEN));
        entityManager.persist(bookingOf(OWNER, handbike, LocalTime.of(8, 0), LocalTime.of(9, 0)));
        AccessibleBooking cancelled = bookingOf(OTHER_USER, handbike, LocalTime.NOON,
                LocalTime.of(13, 0));
        cancelled.cancel(CREATED_AT);
        entityManager.persist(cancelled);
        entityManager.persist(bookingOf(OWNER, otherHandbike, TEN, HALF_PAST_ELEVEN));
        entityManager.flush();

        assertThat(bookingRepository.findByVehicleAndStatusAndEndsAtAfterOrderByStartsAtAsc(
                handbike, BookingStatus.CONFIRMED, at(LocalTime.of(9, 0))))
                .extracting(AccessibleBooking::getStartsAt)
                .containsExactly(at(TEN), at(LocalTime.of(14, 0)));
    }

    @Test
    @Requirement("FM-34")
    void findsABookingOnlyForItsOwnerWithItsVehicleAndStationsLoaded() {
        Long id = entityManager.persistAndGetId(
                bookingOf(OWNER, handbike, TEN, HALF_PAST_ELEVEN), Long.class);
        entityManager.flush();
        entityManager.clear();

        AccessibleBooking found = bookingRepository.findByIdAndUsername(id, OWNER).orElseThrow();

        assertThat(Hibernate.isInitialized(found.getVehicle())).isTrue();
        assertThat(Hibernate.isInitialized(found.getPickupStation())).isTrue();
        assertThat(Hibernate.isInitialized(found.getReturnStation())).isTrue();
        assertThat(bookingRepository.findByIdAndUsername(id, OTHER_USER)).isEmpty();
    }

    @Test
    @Requirement("FM-34")
    void savesThePaymentOfABooking() {
        AccessibleBooking booking =
                entityManager.persist(bookingOf(OWNER, handbike, TEN, HALF_PAST_ELEVEN));
        PaymentMethod card = entityManager.persist(new PaymentMethod(OWNER, "pm_token", "4242"));
        Payment payment = new Payment(PaymentType.ACCESSIBLE_BOOKING, PRICE, card, booking,
                CREATED_AT);
        payment.markCaptured("pi_booking");
        Long paymentId = paymentRepository.save(payment).getId();
        entityManager.flush();
        entityManager.clear();

        Payment found = paymentRepository.findById(paymentId).orElseThrow();

        assertThat(found.getType()).isEqualTo(PaymentType.ACCESSIBLE_BOOKING);
        assertThat(found.getAccessibleBooking().getId()).isEqualTo(booking.getId());
        assertThat(found.getTrip()).isNull();
        assertThat(found.getReservation()).isNull();
    }

    @Test
    @Requirement("FM-35")
    void findsABookingWithItsPassengerAndSupportNeedsLoaded() {
        Long id = entityManager.persistAndGetId(
                bookingOf(OWNER, handbike, TEN, HALF_PAST_ELEVEN), Long.class);
        entityManager.flush();
        entityManager.clear();

        AccessibleBooking found = bookingRepository.findWithPassengerById(id).orElseThrow();
        entityManager.clear();

        assertThat(found.getSupportNeeds()).extracting(SupportNeed::getName)
                .containsExactly(transfer.getName());
        assertThat(found.getReturnStation().getName()).isEqualTo("City Park");
    }

    @Test
    @Requirement("FM-42")
    void countsTheBookingsStartingInThePeriodOutsideTheExcludedStatuses() {
        entityManager.persist(bookingOf(OWNER, handbike, TEN, LocalTime.NOON));
        entityManager.persist(bookingOf(OTHER_USER, otherHandbike, LocalTime.NOON,
                LocalTime.of(14, 0)));
        entityManager.flush();

        assertThat(bookingRepository.countByStartsAtGreaterThanEqualAndStartsAtLessThanAndStatusNotIn(
                at(TEN), at(LocalTime.NOON), NOT_USES)).isEqualTo(1);
        assertThat(bookingRepository.countByStartsAtGreaterThanEqualAndStartsAtLessThanAndStatusNotIn(
                at(TEN), at(LocalTime.NOON), EnumSet.of(BookingStatus.CONFIRMED))).isZero();
    }

    @Test
    @Requirement("FM-42")
    void findsTheBookingsThatShareTimeWithThePeriod() {
        AccessibleBooking morning =
                entityManager.persist(bookingOf(OWNER, handbike, TEN, LocalTime.NOON));
        entityManager.persist(bookingOf(OTHER_USER, otherHandbike, LocalTime.NOON,
                LocalTime.of(14, 0)));
        entityManager.flush();

        assertThat(bookingRepository.findOverlapping(NOT_USES, at(HALF_PAST_ELEVEN),
                at(LocalTime.NOON))).extracting(AccessibleBooking::getId)
                .containsExactly(morning.getId());
        assertThat(bookingRepository.findOverlapping(EnumSet.of(BookingStatus.CONFIRMED),
                at(HALF_PAST_ELEVEN), at(LocalTime.NOON))).isEmpty();
    }
}
