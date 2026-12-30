package com.driveaway.maintenance_service.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

public record ClientMaintenanceRequestDTO(
        @NotBlank @Size(max = 120) String vehicle,
        @NotBlank @Size(max = 120) String service,
        @NotBlank @Size(max = 120) String agency,
        @NotNull LocalDateTime preferredDate,
        @Size(max = 2000) String details
) {}
