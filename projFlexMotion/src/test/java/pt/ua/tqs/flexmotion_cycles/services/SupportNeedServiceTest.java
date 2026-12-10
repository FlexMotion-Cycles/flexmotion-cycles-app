package pt.ua.tqs.flexmotion_cycles.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.data.SupportNeedRepository;
import pt.ua.tqs.flexmotion_cycles.domain.SupportNeed;
import pt.ua.tqs.flexmotion_cycles.domain.VehicleType;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DuplicateSupportNeedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidVehicleTypeException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.SupportNeedNotFoundException;

@ExtendWith(MockitoExtension.class)
class SupportNeedServiceTest {

    private static final String TRANSFER = "Help with the transfer";
    private static final Long NEED_ID = 3L;

    @Mock
    private SupportNeedRepository supportNeedRepository;

    private SupportNeedService service;

    @BeforeEach
    void setUp() {
        service = new SupportNeedService(supportNeedRepository);
    }

    private void savedNeedsAreReturned() {
        when(supportNeedRepository.save(any(SupportNeed.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private SupportNeed existingNeed(Set<VehicleType> eligibleTypes) {
        SupportNeed need = new SupportNeed(TRANSFER, eligibleTypes);
        when(supportNeedRepository.findById(NEED_ID)).thenReturn(Optional.of(need));
        return need;
    }

    /** BR19 boundary: one accessible type is enough. */
    @Test
    @Requirement("FM-35")
    void createsASupportNeedForOneAccessibleType() {
        savedNeedsAreReturned();

        SupportNeed need = service.create("  " + TRANSFER + " ", Set.of(VehicleType.HANDBIKE));

        assertThat(need.getName()).isEqualTo(TRANSFER);
        assertThat(need.getEligibleTypes()).containsExactly(VehicleType.HANDBIKE);
        verify(supportNeedRepository).existsByNameIgnoreCase(TRANSFER);
    }

    @Test
    @Requirement("FM-35")
    void createsASupportNeedForSeveralAccessibleTypes() {
        savedNeedsAreReturned();

        SupportNeed need = service.create(TRANSFER,
                Set.of(VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE));

        assertThat(need.getEligibleTypes())
                .containsExactlyInAnyOrder(VehicleType.HANDBIKE, VehicleType.ADAPTED_TRICYCLE);
    }

    /** BR19 boundary: a need that gives access to no type is refused. */
    @Test
    @Requirement("FM-35")
    void refusesASupportNeedWithoutTypes() {
        Set<VehicleType> noTypes = Set.of();

        assertThatThrownBy(() -> service.create(TRANSFER, noTypes))
                .isInstanceOf(InvalidVehicleTypeException.class);
        verify(supportNeedRepository, never()).save(any());
    }

    /** BR19: conventional vehicles are never booked through support needs. */
    @ParameterizedTest
    @EnumSource(value = VehicleType.class, names = {"E_BIKE", "CARGO_E_BIKE"})
    @Requirement("FM-35")
    void refusesAConventionalType(VehicleType conventional) {
        Set<VehicleType> types = EnumSet.of(VehicleType.HANDBIKE, conventional);

        assertThatThrownBy(() -> service.create(TRANSFER, types))
                .isInstanceOf(InvalidVehicleTypeException.class);
        verify(supportNeedRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-35")
    void refusesANameAlreadyUsedWhateverItsCase() {
        when(supportNeedRepository.existsByNameIgnoreCase("help with the transfer"))
                .thenReturn(true);
        Set<VehicleType> handbike = Set.of(VehicleType.HANDBIKE);

        assertThatThrownBy(() -> service.create("help with the transfer", handbike))
                .isInstanceOf(DuplicateSupportNeedException.class);
        verify(supportNeedRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-35")
    void changesTheEligibleTypesOfASupportNeed() {
        SupportNeed need = existingNeed(Set.of(VehicleType.WHEELCHAIR_BIKE));
        savedNeedsAreReturned();

        SupportNeed changed = service.changeEligibleTypes(NEED_ID, Set.of(VehicleType.HANDBIKE));

        assertThat(changed).isSameAs(need);
        assertThat(changed.getEligibleTypes()).containsExactly(VehicleType.HANDBIKE);
        verify(supportNeedRepository).save(need);
    }

    @Test
    @Requirement("FM-35")
    void refusesToLeaveASupportNeedWithoutTypes() {
        SupportNeed need = existingNeed(Set.of(VehicleType.WHEELCHAIR_BIKE));
        Set<VehicleType> noTypes = Set.of();

        assertThatThrownBy(() -> service.changeEligibleTypes(NEED_ID, noTypes))
                .isInstanceOf(InvalidVehicleTypeException.class);
        assertThat(need.getEligibleTypes()).containsExactly(VehicleType.WHEELCHAIR_BIKE);
        verify(supportNeedRepository, never()).save(any());
    }

    @Test
    @Requirement("FM-35")
    void refusesAConventionalTypeWhenChanging() {
        SupportNeed need = existingNeed(Set.of(VehicleType.WHEELCHAIR_BIKE));
        Set<VehicleType> ebike = Set.of(VehicleType.E_BIKE);

        assertThatThrownBy(() -> service.changeEligibleTypes(NEED_ID, ebike))
                .isInstanceOf(InvalidVehicleTypeException.class);
        assertThat(need.getEligibleTypes()).containsExactly(VehicleType.WHEELCHAIR_BIKE);
    }

    @Test
    @Requirement("FM-35")
    void anUnknownSupportNeedIsNotFound() {
        when(supportNeedRepository.findById(NEED_ID)).thenReturn(Optional.empty());
        Set<VehicleType> handbike = Set.of(VehicleType.HANDBIKE);

        assertThatThrownBy(() -> service.changeEligibleTypes(NEED_ID, handbike))
                .isInstanceOf(SupportNeedNotFoundException.class);
    }

    @Test
    @Requirement("FM-35")
    void listsTheSupportNeedsByName() {
        List<SupportNeed> byName = List.of(new SupportNeed(TRANSFER, Set.of(VehicleType.HANDBIKE)));
        when(supportNeedRepository.findAllByOrderByNameAsc()).thenReturn(byName);

        assertThat(service.list()).isEqualTo(byName);
    }
}
