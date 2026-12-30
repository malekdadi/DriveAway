package tn.driveaway.billing.model;

import java.time.LocalDate;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record Input(@NotBlank @Email @Size(max=150) String email, @NotBlank @Size(max=120) String vehicule,
                 @Min(1) @Max(365) Integer jours, @Positive Long cautionId, LocalDate depart, LocalDate retour,
                 @Positive Long reservationId) {
    public Input(String email, String vehicule, Integer jours, Long cautionId, LocalDate depart, LocalDate retour) {
        this(email, vehicule, jours, cautionId, depart, retour, null);
    }
}
