package pt.ua.tqs.flexmotion_cycles.services.exceptions;

public class AccountBannedException extends RuntimeException {

    public AccountBannedException() {
        super("This account is banned");
    }
}
