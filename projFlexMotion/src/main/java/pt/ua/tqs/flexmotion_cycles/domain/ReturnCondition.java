package pt.ua.tqs.flexmotion_cycles.domain;

/** Condition of an accessible vehicle as its hub technician records it at the return (US-18). */
public enum ReturnCondition {
    OK,
    /** Not fit for the next booking: the vehicle goes to maintenance with a ticket. */
    FAULTY
}