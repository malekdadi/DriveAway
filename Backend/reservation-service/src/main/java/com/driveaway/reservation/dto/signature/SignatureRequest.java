package com.driveaway.reservation.dto.signature;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Code OTP à 6 chiffres reçu par le client. */
public record SignatureRequest(
        @Schema(example = "482913", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "code obligatoire")
        @Pattern(regexp = "\\d{6}", message = "le code doit contenir exactement 6 chiffres")
        String code
) {
}
