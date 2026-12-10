package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.config.TripProperties;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.GeoPoint;
import pt.ua.tqs.flexmotion_cycles.domain.Station;
import pt.ua.tqs.flexmotion_cycles.domain.StationType;

@ExtendWith(MockitoExtension.class)
class TripEndLocatorTest {

    private static final double DOCK_RADIUS_METERS = 5.0;
    private static final double OVERFLOW_RADIUS_METERS = 10.0;
    private static final int CAPACITY = 20;
    private static final GeoPoint CENTRAL = new GeoPoint(40.6405, -8.6538);
    /** Same Earth radius as GeoPoint, so a point placed n metres north is n metres away. */
    private static final double METRES_PER_DEGREE_OF_LATITUDE = Math.toRadians(1) * 6_371_000;

    @Mock
    private StationRepository stationRepository;

    @Mock
    private VehicleRepository vehicleRepository;

    private TripEndLocator locator;
    private Station central;

    @BeforeEach
    void setUp() {
        locator = new TripEndLocator(stationRepository, vehicleRepository,
                new TripProperties(DOCK_RADIUS_METERS));
        central = Station.conventional("Central", CENTRAL, CAPACITY, OVERFLOW_RADIUS_METERS);
    }

    @Test
    @Requirement("FM-30")
    void stationWithAFreeDockEndsTheTripAtTheDock() {
        stations(central);
        docked(19);

        assertThat(locator.locate(metresNorthOfCentral(0)))
                .contains(new TripEndPlace(central, false));
    }

    @Test
    @Requirement("FM-30")
    void overflowZoneIsRefusedWhenOneDockIsFree() {
        stations(central);
        docked(19);

        assertThat(locator.locate(metresNorthOfCentral(8))).isEmpty();
    }

    @Test
    @Requirement("FM-30")
    void overflowZoneIsAllowedWhenEveryDockIsTaken() {
        stations(central);
        docked(20);

        assertThat(locator.locate(metresNorthOfCentral(8)))
                .contains(new TripEndPlace(central, true));
    }

    @Test
    @Requirement("FM-30")
    void positionExactly10MetresAwayIsInTheOverflowZone() {
        stations(central);
        docked(20);

        assertThat(locator.locate(metresNorthOfCentral(10.0)))
                .contains(new TripEndPlace(central, true));
    }

    @Test
    @Requirement("FM-30")
    void position10Point1MetresAwayIsOutsideTheOverflowZone() {
        stations(central);

        assertThat(locator.locate(metresNorthOfCentral(10.1))).isEmpty();
    }

    @Test
    @Requirement("FM-30")
    void fullStationEndsTheTripInItsOverflowZoneEvenNextToTheDocks() {
        stations(central);
        docked(20);

        assertThat(locator.locate(metresNorthOfCentral(0)))
                .contains(new TripEndPlace(central, true));
    }

    @Test
    @Requirement("FM-30")
    void lockFarFromEveryStationEndsNowhere() {
        stations(central);

        assertThat(locator.locate(metresNorthOfCentral(50))).isEmpty();
    }

    @Test
    @Requirement("FM-30")
    void stationWithoutAnOverflowZoneNeverEndsATripThere() {
        stations(new Station("Old", CENTRAL.latitude(), CENTRAL.longitude(), CAPACITY,
                StationType.CONVENTIONAL));

        assertThat(locator.locate(metresNorthOfCentral(8))).isEmpty();
    }

    private void stations(Station... stations) {
        when(stationRepository.findByType(StationType.CONVENTIONAL))
                .thenReturn(List.of(stations));
    }

    private void docked(long vehicles) {
        when(vehicleRepository.countByStationAndStatusNotIn(central,
                StationAvailabilityService.NOT_DOCKED)).thenReturn(vehicles);
    }

    private static GeoPoint metresNorthOfCentral(double metres) {
        return new GeoPoint(CENTRAL.latitude() + metres / METRES_PER_DEGREE_OF_LATITUDE,
                CENTRAL.longitude());
    }
}
