package com.driveaway.maintenance_service.repository;

import com.driveaway.maintenance_service.domain.Immobilisation;
import com.driveaway.maintenance_service.domain.StatutImmobilisation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ImmobilisationRepository extends JpaRepository<Immobilisation, Long> {

    Optional<Immobilisation> findFirstByVehiculeIdAndStatut(Long vehiculeId, StatutImmobilisation statut);

    default Optional<Immobilisation> findByVehiculeIdAndStatut(Long vehiculeId, StatutImmobilisation statut) {
        return findFirstByVehiculeIdAndStatut(vehiculeId, statut);
    }
    List<Immobilisation> findByVehiculeId(Long vehiculeId);
    List<Immobilisation> findByStatut(StatutImmobilisation statut);
}
