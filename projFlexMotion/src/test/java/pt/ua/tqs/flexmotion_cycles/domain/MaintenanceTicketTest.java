package pt.ua.tqs.flexmotion_cycles.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

class MaintenanceTicketTest {

    @Test
    @Requirement("FM-38")
    void deadlineIsOpeningTimePlusTheSla() {
        MaintenanceTicket ticket = new MaintenanceTicket(
                new Vehicle("EB-01", VehicleType.E_BIKE, null), TicketOrigin.STAFF,
                Instant.parse("2026-11-30T10:00:00Z"), Duration.ofHours(48));

        assertThat(ticket.getDeadline()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
    }

    @Test
    @Requirement("FM-39")
    void confirmingDamageRecordsTheLiableUserAndTheRepairCost() {
        MaintenanceTicket ticket = staffTicket();
        User rui = new User("Rui", "rui@valeclaro.test", "hash", LocalDate.of(1990, 1, 1));

        ticket.confirmDamage(rui, new BigDecimal("40.00"));

        assertThat(ticket.isDamageConfirmed()).isTrue();
        assertThat(ticket.getLiableUser()).isSameAs(rui);
        assertThat(ticket.getRepairCost()).isEqualByComparingTo("40.00");
    }

    @Test
    @Requirement("FM-39")
    void damageCannotBeConfirmedTwice() {
        MaintenanceTicket ticket = staffTicket();
        User rui = new User("Rui", "rui@valeclaro.test", "hash", LocalDate.of(1990, 1, 1));
        ticket.confirmDamage(rui, new BigDecimal("40.00"));

        assertThatThrownBy(() -> ticket.confirmDamage(rui, new BigDecimal("40.00")))
                .isInstanceOf(IllegalStateException.class);
    }

    private static MaintenanceTicket staffTicket() {
        return new MaintenanceTicket(new Vehicle("EB-01", VehicleType.E_BIKE, null),
                TicketOrigin.STAFF, Instant.parse("2026-11-30T10:00:00Z"), Duration.ofHours(48));
    }
}
