package pt.ua.tqs.flexmotion_cycles.dto;

import java.time.Instant;

import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.services.AccessToken;

/** The token to send as "Authorization: Bearer ..." until it expires, and who logged in. */
public record LoginResponse(String token, String tokenType, Instant expiresAt, UserResponse user) {

    private static final String BEARER = "Bearer";

    public static LoginResponse from(AccessToken token, User user) {
        return new LoginResponse(token.value(), BEARER, token.expiresAt(), UserResponse.from(user));
    }
}