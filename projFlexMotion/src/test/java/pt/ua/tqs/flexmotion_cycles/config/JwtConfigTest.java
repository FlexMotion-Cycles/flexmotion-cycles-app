package pt.ua.tqs.flexmotion_cycles.config;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import javax.crypto.SecretKey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import pt.ua.tqs.flexmotion_cycles.domain.User;
import pt.ua.tqs.flexmotion_cycles.services.AccessToken;
import pt.ua.tqs.flexmotion_cycles.services.TokenService;

/** The token issued at login is accepted until it expires, and only with the same key. */
class JwtConfigTest {

    private static final String SECRET = "a-test-secret-of-at-least-32-bytes!!";
    private static final String OTHER_SECRET = "another-test-secret-of-32-bytes!!!!";
    private static final JwtProperties PROPERTIES =
            new JwtProperties(SECRET, "flexmotion-cycles", Duration.ofHours(4));
    private static final Instant ISSUED_AT = Instant.parse("2026-11-30T10:00:00Z");
    private static final String EMAIL = "ines@valeclaro.test";

    private final JwtConfig config = new JwtConfig();

    @Test
    @Requirement("FM-19")
    void tokenCarriesTheEmailTheRoleAndTheExpiry() throws Exception {
        AccessToken token = issue(PROPERTIES);

        Jwt jwt = decoderAt(ISSUED_AT, PROPERTIES).decode(token.value());

        assertThat(jwt.getSubject()).isEqualTo(EMAIL);
        assertThat(jwt.getClaimAsStringList(JwtConfig.ROLES_CLAIM)).containsExactly("END_USER");
        assertThat(jwt.getExpiresAt()).isEqualTo(ISSUED_AT.plus(Duration.ofHours(4)));
        assertThat(token.expiresAt()).isEqualTo(jwt.getExpiresAt());
    }

    @Test
    @Requirement("FM-19")
    void expiredTokenIsRejected() throws Exception {
        AccessToken token = issue(PROPERTIES);
        JwtDecoder decoder = decoderAt(ISSUED_AT.plus(Duration.ofHours(5)), PROPERTIES);

        assertThatThrownBy(() -> decoder.decode(token.value()))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    @Requirement("FM-19")
    void tokenSignedWithAnotherKeyIsRejected() throws Exception {
        AccessToken token = issue(PROPERTIES);
        JwtProperties otherKey =
                new JwtProperties(OTHER_SECRET, PROPERTIES.issuer(), PROPERTIES.ttl());

        assertThatThrownBy(() -> decoderAt(ISSUED_AT, otherKey).decode(token.value()))
                .isInstanceOf(BadJwtException.class);
    }

    @Test
    @Requirement("FM-19")
    void secretShorterThan32BytesIsRefused() {
        JwtProperties weak = new JwtProperties("too-short", PROPERTIES.issuer(), PROPERTIES.ttl());

        assertThatThrownBy(() -> config.jwtSigningKey(weak))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @Requirement("FM-19")
    void withoutASecretARandomKeyIsUsed() throws Exception {
        JwtProperties noSecret = new JwtProperties("", PROPERTIES.issuer(), PROPERTIES.ttl());

        assertThat(config.jwtSigningKey(noSecret).getEncoded())
                .hasSizeGreaterThanOrEqualTo(JwtConfig.MIN_SECRET_BYTES);
    }

    private AccessToken issue(JwtProperties properties) throws Exception {
        SecretKey key = config.jwtSigningKey(properties);
        TokenService tokens = new TokenService(config.jwtEncoder(key), properties, clockAt(ISSUED_AT));
        return tokens.issue(new User("Inês", EMAIL, "hash", LocalDate.of(1995, 3, 14)));
    }

    private JwtDecoder decoderAt(Instant now, JwtProperties properties) throws Exception {
        return config.jwtDecoder(config.jwtSigningKey(properties), properties, clockAt(now));
    }

    private static Clock clockAt(Instant now) {
        return Clock.fixed(now, ZoneOffset.UTC);
    }
}