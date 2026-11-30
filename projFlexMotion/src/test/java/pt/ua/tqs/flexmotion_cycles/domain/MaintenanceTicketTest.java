package pt.ua.tqs.flexmotion_cycles.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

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
}
