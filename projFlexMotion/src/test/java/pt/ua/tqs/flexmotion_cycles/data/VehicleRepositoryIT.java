package pt.ua.tqs.flexmotion_cycles.data;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.MaintenanceTicket;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.TicketOrigin;
import pt.ua.tqs.flexmotion_cycles.domain.Vehicle;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleState;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleStatus;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class VehicleRepositoryIT {

    private static final int MIN_BATTERY_LEVEL = 20;
    private static final List<VehicleType> CONVENTIONAL_TYPES =
            List.of(VehicleType.E_BIKE, VehicleType.CARGO_E_BIKE);
    private static final GeoPoint VALE_CLARO_CENTRE = new GeoPoint(40.6405, -8.6538);

    @Autowired
    private VehicleRepository vehicleRepository;

    @Autowired
    private TestEntityManager entityManager;

    private Station central;
    private Station centralSquare;
    private Station riverside;

    @Autowired
    public VehicleRepositoryIT(VehicleRepository vehicleRepository, TestEntityManager entityManager) {
        this.vehicleRepository = vehicleRepository;
        this.entityManager = entityManager;
    }

    @BeforeEach
    void setUp() {
        central = entityManager.persist(
                new Station("Central", 40.6405, -8.6538, 10, StationType.CONVENTIONAL));
        centralSquare = entityManager.persist(
                Station.conventional("Central Square", VALE_CLARO_CENTRE, 20, 10.0));
        riverside = entityManager.persist(
                Station.conventional("Riverside", VALE_CLARO_CENTRE, 20, 10.0));
    }
  
    @Test
    @Requirement("FM-21")
    void savesNewVehicleAsAvailableAtItsStation() {
        Vehicle saved = vehicleRepository.save(
                new Vehicle("EB-0001", VehicleType.E_BIKE, centralSquare));
        entityManager.flush();
        entityManager.clear();

        Vehicle found = vehicleRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getCode()).isEqualTo("EB-0001");
        assertThat(found.getType()).isEqualTo(VehicleType.E_BIKE);
        assertThat(found.getState()).isEqualTo(VehicleState.AVAILABLE);
        assertThat(found.getStation().getId()).isEqualTo(centralSquare.getId());
    }

    @Test
    @Requirement("FM-21")
    void countsOnlyVehiclesDockedAtTheGivenStation() {
        entityManager.persist(new Vehicle("EB-0001", VehicleType.E_BIKE, centralSquare));
        entityManager.persist(new Vehicle("EB-0002", VehicleType.E_BIKE, centralSquare));
        entityManager.persist(new Vehicle("CB-0001", VehicleType.CARGO_E_BIKE, riverside));
        entityManager.flush();

        assertThat(vehicleRepository.countByStationId(centralSquare.getId())).isEqualTo(2);
        assertThat(vehicleRepository.countByStationId(riverside.getId())).isEqualTo(1);
    }

    @Test
    @Requirement("FM-21")
    void findsWhetherAVehicleCodeIsAlreadyRegistered() {
        entityManager.persistAndFlush(new Vehicle("EB-0001", VehicleType.E_BIKE, centralSquare));

        assertThat(vehicleRepository.existsByCode("EB-0001")).isTrue();
        assertThat(vehicleRepository.existsByCode("EB-0002")).isFalse();
    }

    @Test
    @Requirement("FM-21")
    void rejectsTwoVehiclesWithTheSameCode() {
        vehicleRepository.saveAndFlush(new Vehicle("EB-0001", VehicleType.E_BIKE, centralSquare));
        Vehicle duplicate = new Vehicle("EB-0001", VehicleType.HANDBIKE, riverside);

        assertThatThrownBy(() -> vehicleRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @Requirement("FM-22")
    @DisplayName("A saved vehicle is found with its state")
    void savedVehicleIsFoundWithItsState() {
        Vehicle saved = persistNewVehicle();
        Vehicle found = vehicleRepository.findById(saved.getId()).orElseThrow();

        assertNotNull(found.getId());
        assertEquals(VehicleState.AVAILABLE, found.getState());
        assertEquals(0L, found.getVersion());
    }
    
    @Test
    @Requirement("FM-22")
    @DisplayName("A state change is persisted and increments the version")
    void stateChangeIsPersistedAndIncrementsVersion() {
        Vehicle saved = persistNewVehicle();
        Vehicle found = vehicleRepository.findById(saved.getId()).orElseThrow();

        found.setState(VehicleState.MAINTENANCE);
        vehicleRepository.saveAndFlush(found);
        entityManager.clear();

        Vehicle reloaded = vehicleRepository.findById(found.getId()).orElseThrow();
        
        assertEquals(VehicleState.MAINTENANCE, reloaded.getState());
        assertTrue(reloaded.getVersion() > 0L);
    }

    @Test
    @Requirement("FM-22")
    @DisplayName("A concurrent state change on a stale copy is rejected (optimistic locking)")
    void concurrentStateChangeIsRejected() {
        Long id = persistNewVehicle().getId();

        Vehicle vehicle = vehicleRepository.findById(id).orElseThrow();
        entityManager.detach(vehicle);

        Vehicle currVehicle = vehicleRepository.findById(id).orElseThrow();
        currVehicle.setState(VehicleState.IN_USE);
        vehicleRepository.saveAndFlush(currVehicle);

        vehicle.setState(VehicleState.MAINTENANCE);

        assertThrows(ObjectOptimisticLockingFailureException.class, () -> vehicleRepository.saveAndFlush(vehicle));
        
    }

    @Test
    @Requirement("FM-27")
    void listsAvailableEbikeAtMinimumBattery() {
        persistVehicle("EB-01", VehicleType.E_BIKE, 20);

        assertThat(findEligibleCodes()).containsExactly("EB-01");
    }

    @Test
    @Requirement("FM-27")
    void excludesEbikeBelowMinimumBattery() {
        persistVehicle("EB-01", VehicleType.E_BIKE, 19);

        assertThat(findEligibleCodes()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = VehicleStatus.class, names = {"RESERVED", "IN_USE", "MAINTENANCE"})
    @Requirement("FM-27")
    void excludesVehiclesThatAreNotAvailable(VehicleStatus status) {
        Vehicle vehicle = persistVehicle("EB-02", VehicleType.E_BIKE, 80);
        forceStatus(vehicle, status);

        assertThat(findEligibleCodes()).isEmpty();
    }

    @Test
    @Requirement("FM-27")
    void excludesVehicleWithOpenTicket() {
        Vehicle vehicle = persistVehicle("EB-03", VehicleType.E_BIKE, 80);
        entityManager.persist(new MaintenanceTicket(vehicle, TicketOrigin.STAFF,
                Instant.parse("2026-11-22T09:00:00Z"), Duration.ofHours(48)));

        assertThat(findEligibleCodes()).isEmpty();
    }

    @Test
    @Requirement("FM-27")
    void excludesAccessibleVehicles() {
        persistVehicle("WB-01", VehicleType.WHEELCHAIR_BIKE, 90);

        assertThat(findEligibleCodes()).isEmpty();
    }
    
    @Test
    @Requirement("FM-27")
    void countsOnlyVehiclesThatOccupyADock() {
        persistVehicle("EB-01", VehicleType.E_BIKE, 80);
        forceStatus(persistVehicle("EB-02", VehicleType.E_BIKE, 80), VehicleStatus.MAINTENANCE);
        forceStatus(persistVehicle("EB-03", VehicleType.E_BIKE, 80), VehicleStatus.IN_USE);

        long docked = vehicleRepository.countByStationAndStatusNotIn(central,
                EnumSet.of(VehicleStatus.IN_USE, VehicleStatus.REMOVED));

        assertThat(docked).isEqualTo(2);
    }
    
    @Test
    @Requirement("FM-42")
    void countsTheFleetWithoutRemovedVehicles() {
        persistVehicle("EB-01", VehicleType.E_BIKE, 80);
        forceStatus(persistVehicle("EB-02", VehicleType.E_BIKE, 80), VehicleStatus.MAINTENANCE);
        forceStatus(persistVehicle("EB-03", VehicleType.E_BIKE, 80), VehicleStatus.REMOVED);

        assertThat(vehicleRepository.countByStatusNot(VehicleStatus.REMOVED)).isEqualTo(2);
    }

    /** BR23 + BR4: same type, same station, AVAILABLE, battery at least 20 %, no open ticket. */
    @Test
    @Requirement("FM-24")
    void findsReplacementsOnlyAmongBookableVehiclesOfTheSameTypeAtTheStation() {
        Vehicle unavailable = persistVehicle("EB-01", VehicleType.E_BIKE, 80);
        persistVehicle("EB-02", VehicleType.E_BIKE, 20);
        persistVehicle("EB-03", VehicleType.E_BIKE, 19);
        persistVehicle("CB-01", VehicleType.CARGO_E_BIKE, 80);
        entityManager.persist(new Vehicle("EB-04", VehicleType.E_BIKE, 80, riverside));
        Vehicle ticketed = persistVehicle("EB-05", VehicleType.E_BIKE, 80);
        entityManager.persist(new MaintenanceTicket(ticketed, TicketOrigin.STAFF,
                Instant.parse("2026-12-14T08:00:00Z"), Duration.ofHours(48)));
        forceStatus(persistVehicle("EB-06", VehicleType.E_BIKE, 80), VehicleStatus.MAINTENANCE);

        assertThat(replacementCodesFor(unavailable)).containsExactly("EB-02");
    }

    @Test
    @Requirement("FM-24")
    void listsTheMostChargedReplacementFirstThenByCode() {
        Vehicle unavailable = persistVehicle("EB-01", VehicleType.E_BIKE, 80);
        persistVehicle("EB-04", VehicleType.E_BIKE, 60);
        persistVehicle("EB-02", VehicleType.E_BIKE, 60);
        persistVehicle("EB-03", VehicleType.E_BIKE, 90);

        assertThat(replacementCodesFor(unavailable)).containsExactly("EB-03", "EB-02", "EB-04");
    }

    private Vehicle persistVehicle(String code, VehicleType type, int batteryLevel) {
        return entityManager.persist(new Vehicle(code, type, batteryLevel, central));
    }

    /** Test fixture only: lifecycle transitions belong to US-04 and are not exposed yet. */
    private void forceStatus(Vehicle vehicle, VehicleStatus status) {
        entityManager.flush();
        entityManager.getEntityManager()
                .createQuery("UPDATE Vehicle v SET v.status = :status WHERE v.id = :id")
                .setParameter("status", status)
                .setParameter("id", vehicle.getId())
                .executeUpdate();
        entityManager.clear();
    }

    private List<String> findEligibleCodes() {
        return vehicleRepository
                .findAvailableWithoutOpenTicket(MIN_BATTERY_LEVEL, CONVENTIONAL_TYPES)
                .stream()
                .map(Vehicle::getCode)
                .toList();
    }

    private List<String> replacementCodesFor(Vehicle unavailable) {
        entityManager.flush();
        Vehicle vehicle = vehicleRepository.findByCode(unavailable.getCode()).orElseThrow();
        return vehicleRepository
                .findReplacements(vehicle.getStation(), vehicle.getType(), MIN_BATTERY_LEVEL,
                        vehicle)
                .stream()
                .map(Vehicle::getCode)
                .toList();
    }

    private Vehicle persistNewVehicle() {
        Vehicle vehicle = entityManager.persistFlushFind(new Vehicle("EB-001", VehicleType.E_BIKE, null));
        entityManager.clear();
        return vehicle;
    }
}