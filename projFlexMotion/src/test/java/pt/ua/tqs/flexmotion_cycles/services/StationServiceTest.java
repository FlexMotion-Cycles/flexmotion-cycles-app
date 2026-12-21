package pt.ua.tqs.flexmotion_cycles.services;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.UserRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Role;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.dto.StationRequest;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidStationException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.StationNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TechnicianNotEligibleException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.UserNotFoundException;

@ExtendWith(MockitoExtension.class)
class StationServiceTest {

    private static final LocalTime NINE_AM = LocalTime.of(9, 0);
    private static final LocalTime SIX_PM = LocalTime.of(18, 0);

    @Mock
    private StationRepository stationRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private StationService stationService;

    @Test
    @Requirement("FM-21")
    void refusesStationWithZeroDocks() {
        StationRequest request = conventionalStation(0);

        assertThatThrownBy(() -> stationService.registerStation(request))
                .isInstanceOf(InvalidStationException.class);
        verify(stationRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-21")
    void acceptsStationWithOneDock() {
        when(stationRepository.save(any(Station.class))).then(returnsFirstArg());

        Station station = stationService.registerStation(conventionalStation(1));

        assertThat(station.getDockCapacity()).isEqualTo(1);
        verify(stationRepository).save(station);
    }

    @Test
    @Requirement("FM-21")
    void givesConventionalStationAnOverflowZoneOfTenMetres() {
        when(stationRepository.save(any(Station.class))).then(returnsFirstArg());

        Station station = stationService.registerStation(conventionalStation(20));

        assertThat(station.getType()).isEqualTo(StationType.CONVENTIONAL);
        assertThat(station.getName()).isEqualTo("Central Square");
        assertThat(station.getLocation()).isEqualTo(new GeoPoint(40.6405, -8.6538));
        assertThat(station.getOverflowRadiusMeters()).isEqualTo(10.0);
        assertThat(station.getTechnicianFrom()).isNull();
    }

    @Test
    @Requirement("FM-21")
    void registersAccessibleHubWithStepFreeAccessAndTechnicianHours() {
        when(stationRepository.save(any(Station.class))).then(returnsFirstArg());

        Station station = stationService.registerStation(accessibleHub(true, NINE_AM, SIX_PM));

        assertThat(station.getType()).isEqualTo(StationType.ACCESSIBLE);
        assertThat(station.getStepFreeAccess()).isTrue();
        assertThat(station.getTechnicianFrom()).isEqualTo(NINE_AM);
        assertThat(station.getTechnicianTo()).isEqualTo(SIX_PM);
        assertThat(station.getOverflowRadiusMeters()).isNull();
    }

    @Test
    @Requirement("FM-21")
    void refusesAccessibleHubWithoutStepFreeAccessInformation() {
        StationRequest request = accessibleHub(null, NINE_AM, SIX_PM);

        assertThatThrownBy(() -> stationService.registerStation(request))
                .isInstanceOf(InvalidStationException.class);
        verify(stationRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-21")
    void refusesAccessibleHubWithoutTechnicianStartTime() {
        StationRequest request = accessibleHub(true, null, SIX_PM);

        assertThatThrownBy(() -> stationService.registerStation(request))
                .isInstanceOf(InvalidStationException.class);
        verify(stationRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-21")
    void refusesAccessibleHubWithoutTechnicianEndTime() {
        StationRequest request = accessibleHub(true, NINE_AM, null);

        assertThatThrownBy(() -> stationService.registerStation(request))
                .isInstanceOf(InvalidStationException.class);
        verify(stationRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-21")
    void refusesAccessibleHubWhoseTechnicianHoursDoNotEndAfterTheyStart() {
        StationRequest request = accessibleHub(true, NINE_AM, NINE_AM);

        assertThatThrownBy(() -> stationService.registerStation(request))
                .isInstanceOf(InvalidStationException.class);
        verify(stationRepository, never()).save(any());
    }

    private static StationRequest conventionalStation(int docks) {
        return new StationRequest("Central Square", 40.6405, -8.6538,
                StationType.CONVENTIONAL, docks, null, null, null);
    }

    private static StationRequest accessibleHub(Boolean stepFreeAccess, LocalTime from,
            LocalTime to) {
        return new StationRequest("Marginal Accessible Hub", 40.6405, -8.6538,
                StationType.ACCESSIBLE, 6, stepFreeAccess, from, to);
    }

    private static final Long HUB_ID = 4L;
    private static final Long USER_ID = 9L;
    private static final String BRUNO = "bruno@valeclaro.test";

    private Station hubWithId(Station station) {
        when(stationRepository.findWithTechniciansById(HUB_ID)).thenReturn(Optional.of(station));
        return station;
    }

    private User userWithRole(Role role) {
        User user = new User("Bruno Lopes", BRUNO, "hash", LocalDate.of(1994, 3, 2));
        user.changeRole(role);
        when(userRepository.findById(USER_ID)).thenReturn(Optional.of(user));
        return user;
    }

    private static Station marginalHub() {
        return Station.accessible("Marginal", new GeoPoint(40.64, -8.65), 4, true, NINE_AM,
                SIX_PM);
    }

    @Test
    @Requirement("FM-35")
    void listsTheAccessibleHubsWithTheirTechnicians() {
        Station hub = marginalHub();
        when(stationRepository.findWithTechniciansByTypeOrderByNameAsc(StationType.ACCESSIBLE))
                .thenReturn(List.of(hub));

        assertThat(stationService.hubsWithTechnicians()).containsExactly(hub);
    }

    @Test
    @Requirement("FM-35")
    void assignsAnOperatorAsTechnicianOfAHub() {
        Station hub = hubWithId(marginalHub());
        userWithRole(Role.OPERATOR);
        when(stationRepository.save(any())).then(returnsFirstArg());

        Station staffed = stationService.assignTechnician(HUB_ID, USER_ID);

        assertThat(staffed.isStaffedBy(BRUNO)).isTrue();
        verify(stationRepository).save(hub);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"END_USER", "CLIENT_MANAGER", "ADMIN"})
    @Requirement("FM-35")
    void refusesATechnicianWhoIsNotAnOperator(Role role) {
        Station hub = hubWithId(marginalHub());
        userWithRole(role);

        assertThatThrownBy(() -> stationService.assignTechnician(HUB_ID, USER_ID))
                .isInstanceOf(TechnicianNotEligibleException.class);
        assertThat(hub.getTechnicians()).isEmpty();
        verify(stationRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-35")
    void refusesATechnicianAtAConventionalStation() {
        hubWithId(Station.conventional("Central", new GeoPoint(40.64, -8.65), 10, 10.0));

        assertThatThrownBy(() -> stationService.assignTechnician(HUB_ID, USER_ID))
                .isInstanceOf(InvalidStationException.class);
        verify(stationRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-35")
    void anUnknownStationOrUserIsNotFound() {
        when(stationRepository.findWithTechniciansById(HUB_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> stationService.assignTechnician(HUB_ID, USER_ID))
                .isInstanceOf(StationNotFoundException.class);

        hubWithId(marginalHub());
        when(userRepository.findById(USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> stationService.assignTechnician(HUB_ID, USER_ID))
                .isInstanceOf(UserNotFoundException.class);
    }

    /** A technician who is no longer an operator can still be removed. */
    @Test
    @Requirement("FM-35")
    void removesATechnicianFromAHub() {
        Station hub = hubWithId(marginalHub());
        User bruno = userWithRole(Role.OPERATOR);
        hub.addTechnician(bruno);
        bruno.changeRole(Role.END_USER);
        when(stationRepository.save(any())).then(returnsFirstArg());

        Station unstaffed = stationService.removeTechnician(HUB_ID, USER_ID);

        assertThat(unstaffed.isStaffedBy(BRUNO)).isFalse();
    }
}