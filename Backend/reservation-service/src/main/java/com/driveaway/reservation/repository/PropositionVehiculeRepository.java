package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.PropositionVehicule;
import com.driveaway.reservation.model.StatutProposition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface PropositionVehiculeRepository extends JpaRepository<PropositionVehicule, Long> {

    List<PropositionVehicule> findByDemandeIdOrderByIdProposition(Long demandeId);

    List<PropositionVehicule> findByDemandeIdAndStatut(Long demandeId, StatutProposition statut);

    List<PropositionVehicule> findByStatutAndExpireABefore(StatutProposition statut, LocalDateTime limite);
}
