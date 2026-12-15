package pt.ua.tqs.flexmotion_cycles.data;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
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
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.TicketStatus;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MaintenanceTicketRepositoryIT {

    private static final Instant OPENED_AT = Instant.parse("2026-11-22T16:05:00Z");
    private static final Duration SLA = Duration.ofHours(48);
    private static final Duration HOUR = Duration.ofHours(1);

    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final TestEntityManager entityManager;

    private Vehicle vehicle;
    private Vehicle otherVehicle;

    @Autowired
    MaintenanceTicketRepositoryIT(MaintenanceTicketRepository maintenanceTicketRepository,
            TestEntityManager entityManager) {
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.entityManager = entityManager;
    }

    @BeforeEach
    void setUp() {
        Station station = entityManager.persist(
                new Station("Telemetry Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        vehicle = entityManager.persist(new Vehicle("EB-0001", VehicleType.E_BIKE, station));
        otherVehicle = entityManager.persist(new Vehicle("EB-0002", VehicleType.E_BIKE, station));
    }

    @Test
    @Requirement("FM-26")
    void findsOpenFaultTicketOfTheVehicle() {
        entityManager.persist(
                MaintenanceTicket.forFaultEvent(vehicle, "BRAKE_FAILURE", OPENED_AT, SLA));

        assertThat(openFaultTicketExists(vehicle)).isTrue();
    }

    @Test
    @Requirement("FM-26")
    void ignoresOpenTicketOfAnotherOrigin() {
        entityManager.persist(new MaintenanceTicket(vehicle, TicketOrigin.STAFF, OPENED_AT, SLA));

        assertThat(openFaultTicketExists(vehicle)).isFalse();
    }

    @Test
    @Requirement("FM-26")
    void ignoresFaultTicketOfAnotherVehicle() {
        entityManager.persist(
                MaintenanceTicket.forFaultEvent(otherVehicle, "BRAKE_FAILURE", OPENED_AT, SLA));

        assertThat(openFaultTicketExists(vehicle)).isFalse();
    }

    @Test
    @Requirement("FM-23")
    void findsOpenTicketsDueFirstFirstWithTheirVehicle() {
        MaintenanceTicket dueLater = entityManager.persist(
                new MaintenanceTicket(vehicle, TicketOrigin.STAFF, OPENED_AT, SLA));
        MaintenanceTicket dueFirst = entityManager.persist(new MaintenanceTicket(otherVehicle,
                TicketOrigin.STAFF, OPENED_AT.minus(Duration.ofHours(1)), SLA));
        MaintenanceTicket closed = new MaintenanceTicket(vehicle, TicketOrigin.STAFF,
                OPENED_AT.minus(Duration.ofHours(2)), SLA);
        closed.close(OPENED_AT);
        entityManager.persist(closed);
        entityManager.flush();
        entityManager.clear();

        List<MaintenanceTicket> open =
                maintenanceTicketRepository.findByStatusOrderByDeadlineAscIdAsc(TicketStatus.OPEN);

        assertThat(open).extracting(MaintenanceTicket::getId)
                .containsExactly(dueFirst.getId(), dueLater.getId());
        assertThat(open).allSatisfy(ticket ->
                assertThat(Hibernate.isInitialized(ticket.getVehicle())).isTrue());
    }

    @Test
    @Requirement("FM-42")
    void findsTheTicketsOpenDuringThePeriodOfVehiclesNotRemoved() {
        Instant end = OPENED_AT.plus(Duration.ofDays(1));
        MaintenanceTicket stillOpen = entityManager.persist(
                new MaintenanceTicket(vehicle, TicketOrigin.STAFF, OPENED_AT.minus(HOUR), SLA));
        MaintenanceTicket closedInside =
                persistClosedTicket(otherVehicle, OPENED_AT.minus(HOUR), OPENED_AT.plus(HOUR));
        persistClosedTicket(vehicle, OPENED_AT.minus(HOUR.multipliedBy(2)), OPENED_AT);
        entityManager.persist(new MaintenanceTicket(otherVehicle, TicketOrigin.STAFF, end, SLA));
        Vehicle removed = new Vehicle("EB-0003", VehicleType.E_BIKE, vehicle.getStation());
        removed.setState(VehicleState.REMOVED);
        entityManager.persist(removed);
        entityManager.persist(new MaintenanceTicket(removed, TicketOrigin.STAFF, OPENED_AT, SLA));
        entityManager.flush();

        assertThat(maintenanceTicketRepository.findOverlapping(OPENED_AT, end))
                .extracting(MaintenanceTicket::getId)
                .containsExactlyInAnyOrder(stillOpen.getId(), closedInside.getId());
    }

    @Test
    @Requirement("FM-42")
    void findsTheTicketsClosedDuringThePeriod() {
        Instant end = OPENED_AT.plus(Duration.ofDays(1));
        MaintenanceTicket closedAtStart =
                persistClosedTicket(vehicle, OPENED_AT.minus(HOUR), OPENED_AT);
        persistClosedTicket(otherVehicle, OPENED_AT, end);
        entityManager.persist(new MaintenanceTicket(vehicle, TicketOrigin.STAFF, OPENED_AT, SLA));
        entityManager.flush();

        assertThat(maintenanceTicketRepository
                .findByClosedAtGreaterThanEqualAndClosedAtLessThan(OPENED_AT, end))
                .extracting(MaintenanceTicket::getId)
                .containsExactly(closedAtStart.getId());
    }

    private MaintenanceTicket persistClosedTicket(Vehicle target, Instant openedAt,
            Instant closedAt) {
        MaintenanceTicket ticket = new MaintenanceTicket(target, TicketOrigin.STAFF, openedAt, SLA);
        ticket.close(closedAt);
        return entityManager.persist(ticket);
    }

    private boolean openFaultTicketExists(Vehicle target) {
        return maintenanceTicketRepository.existsByVehicleAndOriginAndStatus(
                target, TicketOrigin.FAULT_EVENT, TicketStatus.OPEN);
    }
}
