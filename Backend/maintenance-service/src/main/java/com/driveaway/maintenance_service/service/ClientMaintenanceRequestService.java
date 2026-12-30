package com.driveaway.maintenance_service.service;

import com.driveaway.maintenance_service.domain.ClientMaintenanceRequest;
import com.driveaway.maintenance_service.dto.ClientMaintenanceRequestDTO;
import com.driveaway.maintenance_service.dto.ClientMaintenanceRequestResponseDTO;
import com.driveaway.maintenance_service.repository.ClientMaintenanceRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional
public class ClientMaintenanceRequestService {

    private final ClientMaintenanceRequestRepository repository;

    public ClientMaintenanceRequestService(ClientMaintenanceRequestRepository repository) {
        this.repository = repository;
    }

    public ClientMaintenanceRequestResponseDTO create(String clientId, ClientMaintenanceRequestDTO request) {
        ClientMaintenanceRequest entity = new ClientMaintenanceRequest();
        entity.setClientId(clientId);
        entity.setVehicle(request.vehicle().trim());
        entity.setService(request.service().trim());
        entity.setAgency(request.agency().trim());
        entity.setPreferredDate(request.preferredDate());
        entity.setDetails(request.details() == null ? null : request.details().trim());
        entity.setCreatedAt(LocalDateTime.now());
        return toResponse(repository.save(entity));
    }

    @Transactional(readOnly = true)
    public List<ClientMaintenanceRequestResponseDTO> findByClientId(String clientId) {
        return repository.findByClientIdOrderByCreatedAtDesc(clientId.trim()).stream()
                .map(this::toResponse)
                .toList();
    }

    private ClientMaintenanceRequestResponseDTO toResponse(ClientMaintenanceRequest request) {
        return new ClientMaintenanceRequestResponseDTO(
                request.getId(),
                request.getVehicle(),
                request.getService(),
                request.getAgency(),
                request.getPreferredDate(),
                request.getDetails(),
                request.getCreatedAt()
        );
    }
}
