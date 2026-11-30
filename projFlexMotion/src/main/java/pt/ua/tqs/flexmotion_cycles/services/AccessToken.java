package pt.ua.tqs.flexmotion_cycles.services;

import java.time.Instant;

/** A signed access token (JWT) and the moment it stops being accepted. */
public record AccessToken(String value, Instant expiresAt) {
}