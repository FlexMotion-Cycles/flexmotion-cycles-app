package pt.ua.tqs.flexmotion_cycles.services.exceptions;

public class DamageReportRefusedException extends RuntimeException {

    public DamageReportRefusedException(Long tripId) {
        super("Damage on trip " + tripId + " can only be reported within the report window");
    }
}
