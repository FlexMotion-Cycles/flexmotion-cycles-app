package pt.ua.tqs.flexmotion_cycles.services.exceptions;

import java.time.LocalDate;

public class InvalidIndicatorsPeriodException extends RuntimeException {

    public InvalidIndicatorsPeriodException(LocalDate from, LocalDate to) {
        super("The period from " + from + " to " + to
                + " must not end before it starts nor after today");
    }
}
