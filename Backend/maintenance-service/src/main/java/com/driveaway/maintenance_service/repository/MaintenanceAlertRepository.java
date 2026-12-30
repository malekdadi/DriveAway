package com.driveaway.maintenance_service.repository;
import com.driveaway.maintenance_service.domain.MaintenanceAlert;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface MaintenanceAlertRepository extends JpaRepository<MaintenanceAlert, Long> {
    List<MaintenanceAlert> findByResolvedFalse();
    List<MaintenanceAlert> findByVehiculeIdAndResolvedFalse(Long vehiculeId);
    Optional<MaintenanceAlert> findFirstByVehiculeIdAndOperationAndTypeAlerteAndResolvedFalse(Long vehiculeId, String operation, String typeAlerte);
}
