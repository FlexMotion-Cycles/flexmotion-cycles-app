package pt.ua.tqs.flexmotion_cycles.boundary;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import pt.ua.tqs.flexmotion_cycles.services.UnlockRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.VehicleNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccessibleBookingNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccessibleBookingRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountBannedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.AccountLockedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.BatterySwapPendingException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.CardDeclinedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DamageConfirmationNotAllowedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DamageConfirmationRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DamageReportRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DockCapacityBelowDockedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DuplicateSupportNeedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.DuplicateVehicleCodeException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.EmailAlreadyRegisteredException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.EmailNotVerifiedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.HubOperationForbiddenException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.HubOperationRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidConfirmationLinkException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidCredentialsException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidIndicatorsPeriodException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidStateTransitionException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidStationException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.InvalidVehicleTypeException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.MaintenanceTicketNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.MaxTripDurationOutOfRangeException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.NoOpenBatterySwapTaskException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.NotificationFailedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.OpenMaintenanceTicketException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PassengerDataForbiddenException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentDeclinedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentGatewayException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentMethodRequiredException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PaymentNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.PendingPaymentException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.ReservationNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.ReservationRefusedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.RoleChangeNotAllowedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.RoleNotAssignableException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.StationFullException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.StationNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.SupportNeedNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TechnicianNotEligibleException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TicketCloseNotAllowedException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.TripNotFoundException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.UnderageException;
import pt.ua.tqs.flexmotion_cycles.services.exceptions.UserNotFoundException;

/** Maps service exceptions to HTTP status codes (RFC 9457 problem details). */
@RestControllerAdvice
public class ApiExceptionHandler {

    static final String LOCKED_UNTIL = "lockedUntil";

    @ExceptionHandler({VehicleNotFoundException.class, TripNotFoundException.class,
            UserNotFoundException.class, ReservationNotFoundException.class,
            PaymentNotFoundException.class, MaintenanceTicketNotFoundException.class,
            AccessibleBookingNotFoundException.class, SupportNeedNotFoundException.class})
    public ProblemDetail handleNotFound(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler({UnlockRefusedException.class, DamageReportRefusedException.class,
            DamageConfirmationRefusedException.class})
    public ProblemDetail handleUnlockRefused(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    /** The request is valid but the sandbox declined the card or the charge (BR2, BR8). */
    @ExceptionHandler({CardDeclinedException.class, PaymentDeclinedException.class})
    public ProblemDetail handleCardDeclined(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.PAYMENT_REQUIRED, exception.getMessage());
    }

    /** The payment gateway could not answer; this is not a declined card. */
    @ExceptionHandler(PaymentGatewayException.class)
    public ProblemDetail handlePaymentGatewayFailure(PaymentGatewayException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "The payment gateway is not available, please try again later");
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ProblemDetail handleConcurrentChange(OptimisticLockingFailureException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "The data was changed by another request, please try again");
    }
  
    @ExceptionHandler(InvalidStationException.class)
    ProblemDetail handleInvalidStation(InvalidStationException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    /** BR19: a conventional type asked for in the accessible search. */
    @ExceptionHandler(InvalidVehicleTypeException.class)
    ProblemDetail handleInvalidVehicleType(InvalidVehicleTypeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    /** BR18: a maximum trip duration outside the contract limits. */
    @ExceptionHandler(MaxTripDurationOutOfRangeException.class)
    ProblemDetail handleMaxTripDurationOutOfRange(MaxTripDurationOutOfRangeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(InvalidIndicatorsPeriodException.class)
    ProblemDetail handleInvalidIndicatorsPeriod(InvalidIndicatorsPeriodException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(StationNotFoundException.class)
    ProblemDetail handleStationNotFound(StationNotFoundException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler({StationFullException.class, DuplicateVehicleCodeException.class,
            InvalidStateTransitionException.class, ReservationRefusedException.class,
            PaymentMethodRequiredException.class, EmailAlreadyRegisteredException.class,
            EmailNotVerifiedException.class, PendingPaymentException.class,
            AccessibleBookingRefusedException.class, DockCapacityBelowDockedException.class,
            NoOpenBatterySwapTaskException.class, BatterySwapPendingException.class,
            OpenMaintenanceTicketException.class, DuplicateSupportNeedException.class,
            HubOperationRefusedException.class})
    ProblemDetail handleConflict(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler({RoleChangeNotAllowedException.class, TicketCloseNotAllowedException.class,
            PassengerDataForbiddenException.class, DamageConfirmationNotAllowedException.class,
            AccountBannedException.class, HubOperationForbiddenException.class})
    ProblemDetail handleRoleChangeNotAllowed(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler({RoleNotAssignableException.class, TechnicianNotEligibleException.class})
    ProblemDetail handleRoleNotAssignable(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    ProblemDetail handleInvalidCredentials(InvalidCredentialsException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, exception.getMessage());
    }

    /** BR3: 423 Locked, with the end of the lock so the page can tell the user when to retry. */
    @ExceptionHandler(AccountLockedException.class)
    ProblemDetail handleAccountLocked(AccountLockedException exception) {
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(HttpStatus.LOCKED, exception.getMessage());
        problem.setProperty(LOCKED_UNTIL, exception.getLockedUntil());
        return problem;
    }

    /** BR1 (under 18) and a confirmation link that is unknown or already used. */
    @ExceptionHandler({UnderageException.class, InvalidConfirmationLinkException.class})
    ProblemDetail handleRefusedAccountRequest(RuntimeException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    /** The mail server could not take the confirmation email; the sign-up was not saved. */
    @ExceptionHandler(NotificationFailedException.class)
    ProblemDetail handleNotificationFailure(NotificationFailedException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                "We could not send the confirmation email, please try again later");
    }
}