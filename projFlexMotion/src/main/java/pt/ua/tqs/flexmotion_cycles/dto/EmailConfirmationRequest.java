package pt.ua.tqs.flexmotion_cycles.dto;

import jakarta.validation.constraints.NotBlank;

/** The token of the confirmation link (?token=), sent by the confirm-email page. */
public record EmailConfirmationRequest(@NotBlank String token) {
}