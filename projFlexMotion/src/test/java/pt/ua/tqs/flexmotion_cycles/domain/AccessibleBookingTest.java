package pt.ua.tqs.flexmotion_cycles.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestPassengers;

class AccessibleBookingTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 12);
    private static final Instant TEN = at(LocalTime.of(10, 0));
    private static final Instant NOON = at(LocalTime.NOON);
    private static final Instant CREATED_AT = Instant.parse("2026-12-09T20:00:00Z");
    private static final BigDecimal PRICE = new BigDecimal("5.00");

    private Station marginal;
    private Vehicle handbike;

    @BeforeEach
    void setUp() {
        marginal = Station.accessible("Marginal", new GeoPoint(40.64, -8.65), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        handbike = new Vehicle("HB-01", VehicleType.HANDBIKE, 95, marginal);
    }

    /** The entity works with instants only; local times are converted by the service. */
    private static Instant at(LocalTime time) {
        return DAY.atTime(time).toInstant(ZoneOffset.UTC);
    }

    private AccessibleBooking booking(Instant start, Instant end) {
        return new AccessibleBooking("rui", handbike, marginal, marginal, start, end, PRICE,
                CREATED_AT, TestPassengers.passengerFor(VehicleType.HANDBIKE));
    }

    @Test
    @Requirement("FM-34")
    void aNewBookingIsConfirmedForItsWindowAndPrice() {
        AccessibleBooking booking = booking(TEN, NOON);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.getUsername()).isEqualTo("rui");
        assertThat(booking.getVehicle()).isSameAs(handbike);
        assertThat(booking.getPickupStation()).isSameAs(marginal);
        assertThat(booking.getReturnStation()).isSameAs(marginal);
        assertThat(booking.getStartsAt()).isEqualTo(TEN);
        assertThat(booking.getEndsAt()).isEqualTo(NOON);
        assertThat(booking.getPrice()).isEqualByComparingTo(PRICE);
        assertThat(booking.getCreatedAt()).isEqualTo(CREATED_AT);
    }

    @ParameterizedTest
    @CsvSource({"12:00, 12:00", "12:00, 11:59"})
    @Requirement("FM-34")
    void aBookingMustEndAfterItStarts(LocalTime start, LocalTime end) {
        assertThatThrownBy(() -> booking(at(start), at(end)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("FM-34")
    void aBookingNeedsItsVehicleAndStations() {
        Passenger passenger = TestPassengers.passengerFor(VehicleType.HANDBIKE);
        assertThatThrownBy(() -> new AccessibleBooking("rui", null, marginal, marginal, TEN,
                NOON, PRICE, CREATED_AT, passenger)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new AccessibleBooking("rui", handbike, marginal, null, TEN,
                NOON, PRICE, CREATED_AT, passenger)).isInstanceOf(NullPointerException.class);
    }

    @Test
    @Requirement("FM-35")
    void aNewBookingKeepsItsPassenger() {
        SupportNeed transfer = TestPassengers.needFor(VehicleType.HANDBIKE);
        Passenger rui = new Passenger("Rui Tavares", true, Set.of(transfer),
                "Keep the wheelchair at the hub");

        AccessibleBooking booking = new AccessibleBooking("rui", handbike, marginal, marginal,
                TEN, NOON, PRICE, CREATED_AT, rui);

        assertThat(booking.getPassengerName()).isEqualTo("Rui Tavares");
        assertThat(booking.usesWheelchair()).isTrue();
        assertThat(booking.getSupportNeeds()).containsExactly(transfer);
        assertThat(booking.getNotes()).isEqualTo("Keep the wheelchair at the hub");
    }

    /** BR21 table: after 10:00-12:00, 12:00-14:00 is accepted and 11:59-13:00 is refused. */
    @ParameterizedTest(name = "{0}-{1} overlaps 10:00-12:00: {2}")
    @CsvSource({
            "12:00, 14:00, false",
            "11:59, 13:00, true",
            "08:00, 10:00, false",
            "08:00, 10:01, true",
            "10:30, 11:00, true",
            "09:00, 13:00, true",
            "10:00, 12:00, true"})
    @Requirement("FM-34")
    void overlapsAnotherWindowOnlyWhenTheyShareTime(LocalTime start, LocalTime end,
            boolean overlaps) {
        assertThat(booking(TEN, NOON).overlaps(at(start), at(end))).isEqualTo(overlaps);
    }

    private static User operator(String email) {
        User operator = new User("Technician", email, "hash", LocalDate.of(1994, 3, 2));
        operator.changeRole(Role.OPERATOR);
        return operator;
    }

    @Test
    @Requirement("FM-35")
    void isStaffedByTheTechniciansOfItsPickUpOrReturnHub() {
        Station cityPark = Station.accessible("City Park", new GeoPoint(40.64, -8.66), 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        marginal.addTechnician(operator("bruno@valeclaro.test"));
        cityPark.addTechnician(operator("marta@valeclaro.test"));
        AccessibleBooking booking = new AccessibleBooking("helena", handbike, cityPark, marginal,
                TEN, NOON, PRICE, CREATED_AT, TestPassengers.passengerFor(VehicleType.HANDBIKE));

        assertThat(booking.isStaffedBy("marta@valeclaro.test")).isTrue();
        assertThat(booking.isStaffedBy("bruno@valeclaro.test")).isTrue();
        assertThat(booking.isStaffedBy("sofia@valeclaro.test")).isFalse();
    }

    @Test
    @Requirement("FM-24")
    void aBookingMovesToAVehicleOfTheSameTypeAndRemembersTheOldOne() {
        AccessibleBooking booking = booking(TEN, NOON);
        Vehicle replacement = new Vehicle("HB-02", VehicleType.HANDBIKE, 90, marginal);

        booking.moveTo(replacement, CREATED_AT);

        assertThat(booking.getVehicle()).isSameAs(replacement);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.getReallocatedFrom()).isEqualTo("HB-01");
        assertThat(booking.getReallocatedAt()).isEqualTo(CREATED_AT);
    }

    @Test
    @Requirement("FM-24")
    void aBookingNeverMovesToAVehicleOfAnotherType() {
        AccessibleBooking booking = booking(TEN, NOON);
        Vehicle tricycle = new Vehicle("AT-01", VehicleType.ADAPTED_TRICYCLE, 90, marginal);

        assertThatThrownBy(() -> booking.moveTo(tricycle, CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(booking.getVehicle()).isSameAs(handbike);
    }

    /** A cancelled booking is final, so its price can only be refunded once (BR23). */
    @Test
    @Requirement("FM-24")
    void aCancelledBookingCannotBeMovedOrCancelledAgain() {
        AccessibleBooking booking = booking(TEN, NOON);
        Vehicle replacement = new Vehicle("HB-02", VehicleType.HANDBIKE, 90, marginal);

        booking.cancel(CREATED_AT);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.getReallocatedAt()).isEqualTo(CREATED_AT);
        assertThatThrownBy(() -> booking.moveTo(replacement, CREATED_AT))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> booking.cancel(CREATED_AT))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @Requirement("FM-36")
    void startingABookingPutsItInProgressAndKeepsTheTime() {
        AccessibleBooking booking = booking(TEN, NOON);
        Instant handedOver = at(LocalTime.of(10, 5));

        booking.start(handedOver);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.IN_PROGRESS);
        assertThat(booking.getStartedAt()).isEqualTo(handedOver);
        assertThat(booking.getReturnedAt()).isNull();
        assertThat(booking.isLate()).isFalse();
    }

    @Test
    @Requirement("FM-36")
    void onlyAConfirmedBookingCanStart() {
        AccessibleBooking started = booking(TEN, NOON);
        started.start(TEN);
        AccessibleBooking cancelled = booking(TEN, NOON);
        cancelled.cancel(CREATED_AT);

        assertThatThrownBy(() -> started.start(TEN)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cancelled.start(TEN))
                .isInstanceOf(IllegalStateException.class);
        assertThat(cancelled.getStartedAt()).isNull();
    }

    @Test
    @Requirement("FM-36")
    void returningABookingCompletesItWithTheActualTimeAndCondition() {
        AccessibleBooking booking = booking(TEN, NOON);
        booking.start(TEN);
        Instant returned = at(LocalTime.of(11, 40));

        booking.complete(returned, ReturnCondition.FAULTY);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
        assertThat(booking.getReturnedAt()).isEqualTo(returned);
        assertThat(booking.getReturnCondition()).isEqualTo(ReturnCondition.FAULTY);
    }

    /** A late return is still recorded, with its actual time; on the end itself it is on time. */
    @ParameterizedTest(name = "returned at {0} after 10:00-12:00: late {1}")
    @CsvSource({"11:30, false", "12:00, false", "12:01, true", "13:15, true"})
    @Requirement("FM-36")
    void aReturnAfterTheEndOfTheWindowIsLate(LocalTime returnedAt, boolean late) {
        AccessibleBooking booking = booking(TEN, NOON);
        booking.start(TEN);

        booking.complete(at(returnedAt), ReturnCondition.OK);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.COMPLETED);
        assertThat(booking.getReturnedAt()).isEqualTo(at(returnedAt));
        assertThat(booking.isLate()).isEqualTo(late);
    }

    @Test
    @Requirement("FM-36")
    void onlyABookingInProgressCanBeReturned() {
        AccessibleBooking confirmed = booking(TEN, NOON);
        AccessibleBooking completed = booking(TEN, NOON);
        completed.start(TEN);
        completed.complete(NOON, ReturnCondition.OK);

        assertThatThrownBy(() -> confirmed.complete(NOON, ReturnCondition.OK))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> completed.complete(NOON, ReturnCondition.FAULTY))
                .isInstanceOf(IllegalStateException.class);
        assertThat(completed.getReturnCondition()).isEqualTo(ReturnCondition.OK);
    }

    @Test
    @Requirement("FM-36")
    void aReturnNeedsAConditionAndCannotComeBeforeTheStart() {
        AccessibleBooking booking = booking(TEN, NOON);
        booking.start(at(LocalTime.of(10, 30)));

        assertThatThrownBy(() -> booking.complete(at(LocalTime.of(10, 29)), ReturnCondition.OK))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> booking.complete(NOON, null))
                .isInstanceOf(NullPointerException.class);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.IN_PROGRESS);
    }

    /** BR23 moves only bookings that have not started: one in progress keeps its vehicle. */
    @Test
    @Requirement("FM-36")
    void aBookingInProgressCannotBeMovedOrCancelled() {
        AccessibleBooking booking = booking(TEN, NOON);
        booking.start(TEN);
        Vehicle replacement = new Vehicle("HB-02", VehicleType.HANDBIKE, 90, marginal);

        assertThatThrownBy(() -> booking.moveTo(replacement, NOON))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> booking.cancel(NOON))
                .isInstanceOf(IllegalStateException.class);
        assertThat(booking.getVehicle()).isSameAs(handbike);
    }
    
    @Test
    @Requirement("FM-37")
    void aConfirmedBookingCanBeMarkedAsNoShowAndKeepsItsVehicleAndPrice() {
        AccessibleBooking booking = booking(TEN, NOON);

        booking.markNoShow();

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.NO_SHOW);
        assertThat(booking.getVehicle()).isSameAs(handbike);
        assertThat(booking.getPrice()).isEqualByComparingTo(PRICE);
        assertThat(booking.getStartedAt()).isNull();
    }

    /** Only a passenger who never arrived is a no-show: a started or closed booking is not. */
    @Test
    @Requirement("FM-37")
    void onlyAConfirmedBookingCanBeMarkedAsNoShow() {
        AccessibleBooking inProgress = booking(TEN, NOON);
        inProgress.start(TEN);
        AccessibleBooking noShow = booking(TEN, NOON);
        noShow.markNoShow();
        AccessibleBooking cancelled = booking(TEN, NOON);
        cancelled.cancel(TEN);

        assertThatThrownBy(inProgress::markNoShow).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(noShow::markNoShow).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(cancelled::markNoShow).isInstanceOf(IllegalStateException.class);
        assertThat(inProgress.getStatus()).isEqualTo(BookingStatus.IN_PROGRESS);
        assertThat(cancelled.getStatus()).isEqualTo(BookingStatus.CANCELLED);
    }
}
