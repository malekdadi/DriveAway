package com.driveaway.maintenance_service.repository;

import com.driveaway.maintenance_service.domain.ClientMaintenanceRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ClientMaintenanceRequestRepository extends JpaRepository<ClientMaintenanceRequest, Long> {
    List<ClientMaintenanceRequest> findByClientIdOrderByCreatedAtDesc(String clientId);
}
