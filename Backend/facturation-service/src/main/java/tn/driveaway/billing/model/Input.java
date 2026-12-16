package tn.driveaway.billing.model;

import java.time.LocalDate;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record Input(@NotBlank @Email @Size(max=150) String email, @NotBlank String vehicule,
                 @Min(1) @Max(365) Integer jours, @Positive Long cautionId, LocalDate depart, LocalDate retour) {}
