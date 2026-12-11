package pt.ua.tqs.flexmotion_cycles.boundary;

import java.math.BigDecimal;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record DamageConfirmationRequest(
        @NotNull @Positive @Digits(integer = 8, fraction = 2) BigDecimal repairCost) {
}
