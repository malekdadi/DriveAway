package com.driveaway.maintenance_service.repository;
import com.driveaway.maintenance_service.domain.MaintenancePlan;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface MaintenancePlanRepository extends JpaRepository<MaintenancePlan, Long> {
    List<MaintenancePlan> findByActiveTrue();
    List<MaintenancePlan> findByVehiculeId(Long vehiculeId);
}
