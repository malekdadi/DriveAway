package com.driveaway.maintenance_service.controller;

import com.driveaway.maintenance_service.dto.ClientMaintenanceRequestDTO;
import com.driveaway.maintenance_service.dto.ClientMaintenanceRequestResponseDTO;
import com.driveaway.maintenance_service.service.ClientMaintenanceRequestService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/maintenance/client-requests")
public class ClientMaintenanceRequestController {

    private final ClientMaintenanceRequestService service;

    public ClientMaintenanceRequestController(ClientMaintenanceRequestService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ClientMaintenanceRequestResponseDTO> create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ClientMaintenanceRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.create(requireClientId(jwt), request));
    }

    @GetMapping
    public ResponseEntity<List<ClientMaintenanceRequestResponseDTO>> list(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(service.findByClientId(requireClientId(jwt)));
    }

    private String requireClientId(Jwt jwt) {
        String clientId = jwt == null ? null : jwt.getSubject();
        if (clientId == null || clientId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session client invalide.");
        }
        return clientId;
    }
}
