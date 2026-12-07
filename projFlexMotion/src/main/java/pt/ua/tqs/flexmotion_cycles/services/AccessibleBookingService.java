package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.stereotype.Service;

import pt.ua.tqs.flexmotion_cycles.config.AccessibleBookingProperties;
import pt.ua.tqs.flexmotion_cycles.config.PricingProperties;
import pt.ua.tqs.flexmotion_cycles.data.AccessibleBookingRepository;
import pt.ua.tqs.flexmotion_cycles.data.MaintenanceTicketRepository;
import pt.ua.tqs.flexmotion_cycles.data.StationRepository;
import pt.ua.tqs.flexmotion_cycles.data.VehicleRepository;
import pt.ua.tqs.flexmotion_cycles.domain.AccessibleBooking;

/** Bookings of accessible vehicles for a day and time, from one hub to another (US-16). */
@Service
public class AccessibleBookingService {

    private final AccessibleBookingRepository bookingRepository;
    private final VehicleRepository vehicleRepository;
    private final StationRepository stationRepository;
    private final MaintenanceTicketRepository maintenanceTicketRepository;
    private final AccountService accountService;
    private final PendingPaymentService pendingPayments;
    private final DepositService depositService;
    private final AccessibleBookingProperties properties;
    private final PricingProperties pricing;
    private final Clock clock;

    public AccessibleBookingService(AccessibleBookingRepository bookingRepository,
            VehicleRepository vehicleRepository, StationRepository stationRepository,
            MaintenanceTicketRepository maintenanceTicketRepository,
            AccountService accountService, PendingPaymentService pendingPayments,
            DepositService depositService, AccessibleBookingProperties properties,
            PricingProperties pricing, Clock clock) {
        this.bookingRepository = bookingRepository;
        this.vehicleRepository = vehicleRepository;
        this.stationRepository = stationRepository;
        this.maintenanceTicketRepository = maintenanceTicketRepository;
        this.accountService = accountService;
        this.pendingPayments = pendingPayments;
        this.depositService = depositService;
        this.properties = properties;
        this.pricing = pricing;
        this.clock = clock;
    }

    public AccessibleBooking book(String username, String vehicleCode, Long returnStationId,
            LocalDate day, LocalTime start, LocalTime end) {
        throw new UnsupportedOperationException("US-16 is not implemented yet");
    }
}
