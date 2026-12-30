package com.driveaway.maintenance_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public record ClientMaintenanceRequestDTO(
        @NotBlank(message = "Le véhicule concerné est obligatoire") @Size(min = 2, max = 120) String vehicle,
        @NotBlank(message = "La prestation est obligatoire") @Size(min = 2, max = 120) String service,
        @NotBlank(message = "L'agence est obligatoire") @Size(min = 2, max = 120) String agency,
        @NotNull(message = "La date souhaitée est obligatoire") LocalDateTime preferredDate,
        @NotBlank(message = "Veuillez décrire le contrôle ou le problème constaté") @Size(min = 3, max = 2000) String details,
        @Positive Long agenceId,
        @Positive Long pointRetraitId,
        @Size(max = 120) String pointRetrait,
        @Positive Long vehiculeId
) {
    public ClientMaintenanceRequestDTO(String vehicle, String service, String agency, LocalDateTime preferredDate, String details) {
        this(vehicle, service, agency, preferredDate, details, null, null, null, null);
    }
}
