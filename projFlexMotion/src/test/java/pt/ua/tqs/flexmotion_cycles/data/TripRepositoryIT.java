package pt.ua.tqs.flexmotion_cycles.data;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.Trip;
import pt.ua.tqs.flexmotion_cycles.domain.TripCost;
import pt.ua.tqs.flexmotion_cycles.domain.TripStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class TripRepositoryIT {

    private static final Instant REQUESTED_AT = Instant.parse("2026-11-22T10:00:00Z");
    private static final Duration TRIP_DURATION = Duration.ofMinutes(20);
    private static final Duration LATER = Duration.ofHours(2);
    private static final int MAX_TRIP_MINUTES = 90;
    private static final List<TripStatus> IN_PROGRESS =
            List.of(TripStatus.UNLOCK_REQUESTED, TripStatus.ACTIVE);
    private static final TripCost COST = new TripCost(new BigDecimal("1.00"), 20, 0,
            new BigDecimal("3.00"), new BigDecimal("0.00"), new BigDecimal("0.00"),
            new BigDecimal("4.00"));
    private static final String OWNER = "ines";
    private static final String OTHER_USER = "rui";

    private final TripRepository tripRepository;
    private final TestEntityManager entityManager;

    private Station central;

    @Autowired
    TripRepositoryIT(TripRepository tripRepository, TestEntityManager entityManager) {
        this.tripRepository = tripRepository;
        this.entityManager = entityManager;
    }

    @BeforeEach
    void setUp() {
        central = entityManager.persist(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
    }

    @Test
    @Requirement("FM-31")
    void findsTheTripInProgressOfTheUserOnlyWithItsVehicle() {
        Trip active = persistActiveTrip(OWNER, "EB-01", REQUESTED_AT);
        persistActiveTrip(OTHER_USER, "EB-02", REQUESTED_AT);
        persistEndedTrip(OWNER, "EB-03", REQUESTED_AT.minus(LATER));
        entityManager.clear();

        assertThat(tripRepository.findFirstByUsernameAndStatusInOrderByRequestedAtDesc(
                OWNER, IN_PROGRESS))
                .hasValueSatisfying(found -> {
                    assertThat(found.getId()).isEqualTo(active.getId());
                    assertThat(Hibernate.isInitialized(found.getVehicle())).isTrue();
                });
    }

    @Test
    @Requirement("FM-31")
    void findsNoTripInProgressWhenAllTheUsersTripsEnded() {
        persistEndedTrip(OWNER, "EB-01", REQUESTED_AT);
        persistActiveTrip(OTHER_USER, "EB-02", REQUESTED_AT);

        assertThat(tripRepository.findFirstByUsernameAndStatusInOrderByRequestedAtDesc(
                OWNER, IN_PROGRESS)).isEmpty();
    }

    @Test
    @Requirement("FM-31")
    void listsTheUsersEndedTripsNewestFirstWithVehicleAndEndStation() {
        Trip older = persistEndedTrip(OWNER, "EB-01", REQUESTED_AT);
        Trip newer = persistEndedTrip(OWNER, "EB-02", REQUESTED_AT.plus(LATER));
        persistActiveTrip(OWNER, "EB-03", REQUESTED_AT.plus(LATER).plus(LATER));
        persistEndedTrip(OTHER_USER, "EB-04", REQUESTED_AT);
        entityManager.clear();

        List<Trip> found = tripRepository.findByUsernameAndStatusOrderByEndedAtDesc(
                OWNER, TripStatus.ENDED);

        assertThat(found).extracting(Trip::getId).containsExactly(newer.getId(), older.getId());
        assertThat(found).allSatisfy(trip -> {
            assertThat(Hibernate.isInitialized(trip.getVehicle())).isTrue();
            assertThat(Hibernate.isInitialized(trip.getEndStation())).isTrue();
        });
    }

    @Test
    @Requirement("FM-30")
    void keepsWhetherTheTripEndedInTheOverflowZone() {
        Trip trip = new Trip(OWNER, persistVehicle("EB-05"), REQUESTED_AT);
        trip.start(REQUESTED_AT, MAX_TRIP_MINUTES);
        trip.endInOverflow(REQUESTED_AT.plus(TRIP_DURATION), central, COST);
        Long id = entityManager.persistFlushFind(trip).getId();
        entityManager.clear();

        assertThat(tripRepository.findById(id)).get()
                .extracting(Trip::isEndedInOverflow).isEqualTo(true);
    }

    private Trip persistActiveTrip(String username, String vehicleCode, Instant requestedAt) {
        Trip trip = new Trip(username, persistVehicle(vehicleCode), requestedAt);
        trip.start(requestedAt, MAX_TRIP_MINUTES);
        return entityManager.persistFlushFind(trip);
    }

    @Test
    @Requirement("FM-39")
    void findsTheLastTripOnTheVehicleThatEndedBeforeTheGivenInstant() {
        Vehicle vehicle = persistVehicle("EB-01");
        persistEndedTrip("ana", vehicle, REQUESTED_AT);
        Trip previous = persistEndedTrip(OTHER_USER, vehicle, REQUESTED_AT.plus(LATER));
        Instant reportingTripStart = REQUESTED_AT.plus(LATER).plus(LATER);
        persistEndedTrip("carla", vehicle, reportingTripStart.plus(LATER));
        persistEndedTrip("duarte", "EB-02", reportingTripStart.minus(TRIP_DURATION.multipliedBy(2)));

        assertThat(tripRepository.findFirstByVehicleAndStatusAndEndedAtBeforeOrderByEndedAtDesc(
                vehicle, TripStatus.ENDED, reportingTripStart))
                .hasValueSatisfying(found -> assertThat(found.getId()).isEqualTo(previous.getId()));
    }

    @Test
    @Requirement("FM-42")
    void countsTheTripsStartedInThePeriod() {
        Instant end = REQUESTED_AT.plus(LATER);
        persistEndedTrip(OWNER, "EB-01", REQUESTED_AT);
        persistActiveTrip(OTHER_USER, "EB-02", end.minusSeconds(1));
        persistActiveTrip(OWNER, "EB-03", end);
        entityManager.persist(new Trip(OTHER_USER, persistVehicle("EB-04"), REQUESTED_AT));
        entityManager.flush();

        assertThat(tripRepository.countByStartedAtGreaterThanEqualAndStartedAtLessThan(
                REQUESTED_AT, end)).isEqualTo(2);
    }

    @Test
    @Requirement("FM-42")
    void findsTheStartedTripsThatShareTimeWithThePeriod() {
        Trip endedInside = persistEndedTrip(OWNER, "EB-01", REQUESTED_AT);
        Trip stillActive = persistActiveTrip(OTHER_USER, "EB-02", REQUESTED_AT.minus(LATER));
        persistEndedTrip(OWNER, "EB-03", REQUESTED_AT.minus(TRIP_DURATION));
        entityManager.persist(new Trip(OTHER_USER, persistVehicle("EB-04"), REQUESTED_AT));
        entityManager.flush();

        assertThat(tripRepository.findStartedOverlapping(REQUESTED_AT, REQUESTED_AT.plus(LATER)))
                .extracting(Trip::getId)
                .containsExactlyInAnyOrder(endedInside.getId(), stillActive.getId());
    }

    private Trip persistEndedTrip(String username, String vehicleCode, Instant requestedAt) {
        return persistEndedTrip(username, persistVehicle(vehicleCode), requestedAt);
    }

    private Trip persistEndedTrip(String username, Vehicle vehicle, Instant requestedAt) {
        Trip trip = new Trip(username, vehicle, requestedAt);
        trip.start(requestedAt, MAX_TRIP_MINUTES);
        trip.end(requestedAt.plus(TRIP_DURATION), central, COST);
        return entityManager.persistFlushFind(trip);
    }

    private Vehicle persistVehicle(String code) {
        return entityManager.persist(new Vehicle(code, VehicleType.E_BIKE, 80, central));
    }
}
