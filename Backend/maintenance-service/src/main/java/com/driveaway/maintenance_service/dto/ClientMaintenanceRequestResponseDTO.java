package com.driveaway.maintenance_service.dto;

import java.time.LocalDateTime;

public record ClientMaintenanceRequestResponseDTO(
        Long id,
        String vehicle,
        String service,
        String agency,
        LocalDateTime preferredDate,
        String details,
        LocalDateTime createdAt,
        Long agenceId,
        Long pointRetraitId,
        String pointRetrait,
        Long vehiculeId
) {}
