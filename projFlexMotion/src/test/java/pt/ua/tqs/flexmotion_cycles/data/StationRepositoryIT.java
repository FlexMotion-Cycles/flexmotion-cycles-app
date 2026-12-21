package pt.ua.tqs.flexmotion_cycles.data;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.EnumSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.TestcontainersConfiguration;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class StationRepositoryIT {

    private static final GeoPoint VALE_CLARO_CENTRE = new GeoPoint(40.6405, -8.6538);

    @Autowired
    private StationRepository stationRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    @Requirement("FM-21")
    void savesConventionalStationWithLocationAndOverflowZone() {
        Station saved = stationRepository.save(
                Station.conventional("Central Square", VALE_CLARO_CENTRE, 20, 10.0));
        entityManager.flush();
        entityManager.clear();

        Station found = stationRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getType()).isEqualTo(StationType.CONVENTIONAL);
        assertThat(found.getName()).isEqualTo("Central Square");
        assertThat(found.getLocation()).isEqualTo(VALE_CLARO_CENTRE);
        assertThat(found.getDockCapacity()).isEqualTo(20);
        assertThat(found.getOverflowRadiusMeters()).isEqualTo(10.0);
        assertThat(found.getTechnicianFrom()).isNull();
    }

    @Test
    @Requirement("FM-21")
    void savesAccessibleHubWithStepFreeAccessAndTechnicianHours() {
        Station saved = stationRepository.save(Station.accessible("Marginal Accessible Hub",
                VALE_CLARO_CENTRE, 6, true, LocalTime.of(9, 0), LocalTime.of(18, 0)));
        entityManager.flush();
        entityManager.clear();

        Station found = stationRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getType()).isEqualTo(StationType.ACCESSIBLE);
        assertThat(found.getStepFreeAccess()).isTrue();
        assertThat(found.getTechnicianFrom()).isEqualTo(LocalTime.of(9, 0));
        assertThat(found.getTechnicianTo()).isEqualTo(LocalTime.of(18, 0));
        assertThat(found.getOverflowRadiusMeters()).isNull();
    }

    @Test
    @Requirement("FM-41")
    void savesTheRulesOfUseSetByTheClientManager() {
        Station saved = stationRepository.save(
                Station.conventional("Town Hall Square", VALE_CLARO_CENTRE, 15, 10.0));
        saved.changeRulesOfUse(20, EnumSet.of(VehicleType.CARGO_E_BIKE));
        entityManager.flush();
        entityManager.clear();

        Station found = stationRepository.findById(saved.getId()).orElseThrow();

        assertThat(found.getDockCapacity()).isEqualTo(20);
        assertThat(found.getAllowedTypes()).containsExactly(VehicleType.CARGO_E_BIKE);
    }

    @Test
    @Requirement("FM-41")
    void staleRulesOfUseAreNotSaved() {
        Station saved = stationRepository.saveAndFlush(
                Station.conventional("Harbour", VALE_CLARO_CENTRE, 15, 10.0));
        entityManager.clear();
        Station stale = stationRepository.findById(saved.getId()).orElseThrow();
        entityManager.detach(stale);
        Station current = stationRepository.findById(saved.getId()).orElseThrow();
        current.changeRulesOfUse(20, EnumSet.of(VehicleType.E_BIKE));
        stationRepository.saveAndFlush(current);

        stale.changeRulesOfUse(18, EnumSet.of(VehicleType.E_BIKE));

        assertThatThrownBy(() -> stationRepository.saveAndFlush(stale))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    @Test
    @Requirement("FM-35")
    void keepsTheTechniciansOfAHub() {
        User bruno = new User("Bruno Lopes", "bruno@valeclaro.test", "hash",
                LocalDate.of(1994, 3, 2));
        bruno.changeRole(Role.OPERATOR);
        entityManager.persist(bruno);
        Station hub = Station.accessible("Marginal Accessible Hub", VALE_CLARO_CENTRE, 6, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        hub.addTechnician(bruno);
        Long id = stationRepository.save(hub).getId();
        entityManager.flush();
        entityManager.clear();

        Station found = stationRepository.findWithTechniciansById(id).orElseThrow();

        assertThat(Hibernate.isInitialized(found.getTechnicians())).isTrue();
        assertThat(found.isStaffedBy("bruno@valeclaro.test")).isTrue();
    }

    /** The admin page reads the technicians after the transaction (open-in-view is off). */
    @Test
    @Requirement("FM-35")
    void listsTheHubsOfAServiceByNameWithTheirTechnicians() {
        User marta = new User("Marta Silva", "marta.hubs@valeclaro.test", "hash",
                LocalDate.of(1994, 3, 2));
        marta.changeRole(Role.OPERATOR);
        entityManager.persist(marta);
        Station zHub = Station.accessible("Z Hubs IT Riverside", VALE_CLARO_CENTRE, 4, true,
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        zHub.addTechnician(marta);
        stationRepository.save(zHub);
        stationRepository.save(Station.accessible("A Hubs IT Marginal", VALE_CLARO_CENTRE, 4,
                true, LocalTime.of(9, 0), LocalTime.of(18, 0)));
        stationRepository.save(Station.conventional("B Hubs IT Central", VALE_CLARO_CENTRE, 10,
                10.0));
        entityManager.flush();
        entityManager.clear();

        var hubs = stationRepository.findWithTechniciansByTypeOrderByNameAsc(
                StationType.ACCESSIBLE).stream()
                .filter(hub -> hub.getName().contains("Hubs IT"))
                .toList();

        assertThat(hubs).extracting(Station::getName)
                .containsExactly("A Hubs IT Marginal", "Z Hubs IT Riverside");
        assertThat(Hibernate.isInitialized(hubs.get(1).getTechnicians())).isTrue();
        assertThat(hubs.get(1).isStaffedBy("marta.hubs@valeclaro.test")).isTrue();
    }
}