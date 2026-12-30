package com.driveaway.maintenance_service.service;

import com.driveaway.maintenance_service.client.AgenceClient;
import com.driveaway.maintenance_service.client.VehiculeClient;
import com.driveaway.maintenance_service.domain.ClientMaintenanceRequest;
import com.driveaway.maintenance_service.dto.ClientMaintenanceRequestDTO;
import com.driveaway.maintenance_service.dto.ClientMaintenanceRequestResponseDTO;
import com.driveaway.maintenance_service.dto.VehiculeDTO;
import com.driveaway.maintenance_service.exception.ResourceNotFoundException;
import com.driveaway.maintenance_service.repository.ClientMaintenanceRequestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@Transactional
public class ClientMaintenanceRequestService {

    private final ClientMaintenanceRequestRepository repository;
    private final VehiculeClient vehiculeClient;
    private final AgenceClient agenceClient;

    public ClientMaintenanceRequestService(ClientMaintenanceRequestRepository repository) {
        this(repository, null, null);
    }

    @Autowired
    public ClientMaintenanceRequestService(ClientMaintenanceRequestRepository repository,
                                           VehiculeClient vehiculeClient,
                                           AgenceClient agenceClient) {
        this.repository = repository;
        this.vehiculeClient = vehiculeClient;
        this.agenceClient = agenceClient;
    }

    public ClientMaintenanceRequestResponseDTO create(String clientId, ClientMaintenanceRequestDTO request) {
        if (request.preferredDate() != null && request.preferredDate().isBefore(LocalDateTime.now().minusMinutes(5))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La date et l'heure souhaitées doivent être dans le futur.");
        }
        String agencyName = request.agency().trim();
        String pointName = request.pointRetrait() == null ? null : request.pointRetrait().trim();
        String vehicleLabel = request.vehicle().trim();

        if (request.agenceId() != null && agenceClient != null) {
            Map<String, Object> ag = agenceClient.getAgence(request.agenceId());
            if (ag != null) {
                if (ag.get("statut") != null && !"ACTIVE".equalsIgnoreCase(String.valueOf(ag.get("statut")))) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "L'agence sélectionnée est actuellement fermée.");
                }
                if (ag.get("nom") != null) {
                    agencyName = String.valueOf(ag.get("nom"));
                }
            }
            if (request.pointRetraitId() != null) {
                Map<String, Object> pt = agenceClient.getPointRetrait(request.agenceId(), request.pointRetraitId());
                if (pt != null && pt.get("nom") != null) {
                    pointName = String.valueOf(pt.get("nom"));
                }
            }
        }

        if (request.vehiculeId() != null && vehiculeClient != null) {
            VehiculeDTO v = vehiculeClient.getVehiculeById(request.vehiculeId());
            if (v == null || v.idVehicule() == null) {
                throw new ResourceNotFoundException("Véhicule introuvable : id=" + request.vehiculeId());
            }
            if (request.agenceId() != null && v.idAgence() != null && !Objects.equals(v.idAgence(), request.agenceId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Le véhicule sélectionné n'est pas rattaché à cette agence.");
            }
            if (request.pointRetraitId() != null && v.idPointRetrait() != null
                    && !Objects.equals(v.idPointRetrait(), request.pointRetraitId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Le véhicule sélectionné n'est pas rattaché à ce point de retrait.");
            }
            vehicleLabel = v.marque() + " " + v.modele() + " · " + v.immatriculation();
        }

        ClientMaintenanceRequest entity = new ClientMaintenanceRequest();
        entity.setClientId(clientId);
        entity.setVehicle(vehicleLabel);
        entity.setService(request.service().trim());
        entity.setAgency(agencyName);
        entity.setAgenceId(request.agenceId());
        entity.setPointRetraitId(request.pointRetraitId());
        entity.setPointRetrait(pointName);
        entity.setVehiculeId(request.vehiculeId());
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
                request.getCreatedAt(),
                request.getAgenceId(),
                request.getPointRetraitId(),
                request.getPointRetrait(),
                request.getVehiculeId()
        );
    }
}
