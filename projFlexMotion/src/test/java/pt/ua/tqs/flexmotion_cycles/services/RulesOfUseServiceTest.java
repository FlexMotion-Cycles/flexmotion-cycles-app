package pt.ua.tqs.flexmotion_cycles.services;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.Mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.PricingProperties;
import pt.ua.tqs.flexmotion_cycles.data.ServicePolicyRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.ServicePolicy;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DockCapacityBelowDockedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidStationException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.MaxTripDurationOutOfRangeException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.StationNotFoundException;

@ExtendWith(MockitoExtension.class)
class RulesOfUseServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-22T10:30:00Z");
    private static final int CONFIGURED_MAX_MINUTES = 90;
    private static final PricingProperties PRICING = new PricingProperties(
            new BigDecimal("1.00"), new BigDecimal("0.15"), new BigDecimal("0.30"),
            CONFIGURED_MAX_MINUTES);
    private static final Long STATION_ID = 7L;
    private static final Set<VehicleType> EBIKES_ONLY = EnumSet.of(VehicleType.E_BIKE);

    @Mock
    private ServicePolicyRepository servicePolicyRepository;

    @Mock
    private StationRepository stationRepository;

    @Mock
    private VehicleRepository vehicleRepository;

    private RulesOfUseService service;
    private Station townHall;

    @BeforeEach
    void setUp() {
        service = new RulesOfUseService(servicePolicyRepository, stationRepository,
                vehicleRepository, PRICING, Clock.fixed(NOW, ZoneOffset.UTC));
        townHall = Station.conventional("Town Hall Square", new GeoPoint(40.6405, -8.6538), 15,
                10.0);
    }

    @Test
    @Requirement("FM-41")
    void listsTheStationsByName() {
        when(stationRepository.findAllByOrderByNameAsc()).thenReturn(List.of(townHall));

        assertThat(service.stations()).containsExactly(townHall);
    }

    @ParameterizedTest(name = "{0} min is refused")
    @ValueSource(ints = {14, 241})
    @Requirement("FM-41")
    void maxTripDurationOutsideTheBr18LimitsIsRefused(int minutes) {
        assertThatThrownBy(() -> service.changeMaxTripMinutes(minutes))
                .isInstanceOf(MaxTripDurationOutOfRangeException.class);
        verify(servicePolicyRepository, never()).save(any());
    }

    @ParameterizedTest(name = "{0} min is accepted from now on")
    @ValueSource(ints = {15, 240})
    @Requirement("FM-41")
    void maxTripDurationWithinTheBr18LimitsAppliesFromNow(int minutes) {
        savedPoliciesAreReturned();

        RulesOfUse rules = service.changeMaxTripMinutes(minutes);

        assertThat(rules.maxTripMinutes()).isEqualTo(minutes);
        assertThat(rules.validFrom()).isEqualTo(NOW);
    }

    @Test
    @Requirement("FM-41")
    void configuredMaximumAppliesUntilTheClientManagerSetsOne() {
        when(servicePolicyRepository.findFirstByValidFromLessThanEqualOrderByValidFromDescIdDesc(
                NOW)).thenReturn(Optional.empty());

        RulesOfUse rules = service.currentRules();

        assertThat(rules.maxTripMinutes()).isEqualTo(CONFIGURED_MAX_MINUTES);
        assertThat(rules.validFrom()).isNull();
    }

    @Test
    @Requirement("FM-41")
    void currentRulesAreThePolicyInForceNow() {
        Instant changedAt = NOW.minusSeconds(3600);
        when(servicePolicyRepository.findFirstByValidFromLessThanEqualOrderByValidFromDescIdDesc(
                NOW)).thenReturn(Optional.of(new ServicePolicy(120, changedAt)));

        RulesOfUse rules = service.currentRules();

        assertThat(rules.maxTripMinutes()).isEqualTo(120);
        assertThat(rules.validFrom()).isEqualTo(changedAt);
    }

    @Test
    @Requirement("FM-41")
    void maximumAtAnInstantIsThePolicyInForceThen() {
        Instant openedAt = Instant.parse("2026-11-22T10:00:00Z");
        when(servicePolicyRepository.findFirstByValidFromLessThanEqualOrderByValidFromDescIdDesc(
                openedAt)).thenReturn(Optional.of(new ServicePolicy(120, openedAt)));

        assertThat(service.maxTripMinutesAt(openedAt)).isEqualTo(120);
    }

    @Test
    @Requirement("FM-41")
    void maximumBeforeAnyPolicyIsTheConfiguredOne() {
        Instant openedAt = Instant.parse("2026-11-22T10:00:00Z");
        when(servicePolicyRepository.findFirstByValidFromLessThanEqualOrderByValidFromDescIdDesc(
                openedAt)).thenReturn(Optional.empty());

        assertThat(service.maxTripMinutesAt(openedAt)).isEqualTo(CONFIGURED_MAX_MINUTES);
    }

    @Test
    @Requirement("FM-41")
    void capacityBelowTheVehiclesDockedIsRefused() {
        stationWithDockedVehicles(12);

        assertThatThrownBy(() -> service.changeStationRules(STATION_ID, 11, EBIKES_ONLY))
                .isInstanceOf(DockCapacityBelowDockedException.class);
        assertThat(townHall.getDockCapacity()).isEqualTo(15);
        verify(stationRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-41")
    void capacityEqualToTheVehiclesDockedIsAccepted() {
        stationWithDockedVehicles(12);
        savedStationsAreReturned();

        Station changed = service.changeStationRules(STATION_ID, 12, EBIKES_ONLY);

        assertThat(changed.getDockCapacity()).isEqualTo(12);
        assertThat(changed.getAllowedTypes()).containsExactly(VehicleType.E_BIKE);
    }

    @Test
    @Requirement("FM-41")
    void capacityBelowOneDockIsRefused() {
        when(stationRepository.findById(STATION_ID)).thenReturn(Optional.of(townHall));

        assertThatThrownBy(() -> service.changeStationRules(STATION_ID, 0, EBIKES_ONLY))
                .isInstanceOf(InvalidStationException.class);
    }

    @Test
    @Requirement("FM-41")
    void accessibleTypesAtAConventionalStationAreRefused() {
        when(stationRepository.findById(STATION_ID)).thenReturn(Optional.of(townHall));

        assertThatThrownBy(() -> service.changeStationRules(STATION_ID, 20,
                EnumSet.of(VehicleType.WHEELCHAIR_BIKE)))
                .isInstanceOf(InvalidStationException.class);
        verify(stationRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-41")
    void rulesOfAnUnknownStationAreRefused() {
        when(stationRepository.findById(STATION_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changeStationRules(STATION_ID, 20, EBIKES_ONLY))
                .isInstanceOf(StationNotFoundException.class);
    }

    private void stationWithDockedVehicles(long docked) {
        when(stationRepository.findById(STATION_ID)).thenReturn(Optional.of(townHall));
        when(vehicleRepository.countByStationAndStatusNotIn(townHall,
                StationAvailabilityService.NOT_DOCKED)).thenReturn(docked);
    }

    private void savedPoliciesAreReturned() {
        when(servicePolicyRepository.save(any(ServicePolicy.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void savedStationsAreReturned() {
        when(stationRepository.save(any(Station.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }
}