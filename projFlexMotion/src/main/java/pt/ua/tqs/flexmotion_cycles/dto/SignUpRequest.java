package pt.ua.tqs.flexmotion_cycles.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;

/** US-01: name, email, date of birth and password are required. */
public record SignUpRequest(
        @NotBlank @Size(max = SignUpRequest.NAME_MAX_LENGTH) String name,
        @NotBlank @Email @Size(max = SignUpRequest.EMAIL_MAX_LENGTH) String email,
        @NotNull @Past LocalDate birthDate,
        @NotBlank
        @Size(min = SignUpRequest.PASSWORD_MIN_LENGTH, max = SignUpRequest.PASSWORD_MAX_LENGTH)
        String password) {

    public static final int NAME_MAX_LENGTH = 100;
    /** Longest email address allowed by the SMTP standard (RFC 5321). */
    public static final int EMAIL_MAX_LENGTH = 254;
    /** US-01: the password has at least 8 characters. */
    public static final int PASSWORD_MIN_LENGTH = 8;
    /** BCrypt only reads the first 72 bytes of a password. */
    public static final int PASSWORD_MAX_LENGTH = 72;
}