package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.DemandeAttente;
import com.driveaway.reservation.model.StatutDemandeAttente;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface DemandeAttenteRepository extends JpaRepository<DemandeAttente, Long> {

    /** File d'un véhicule, dans l'ordre d'arrivée (FIFO). */
    List<DemandeAttente> findByVehiculeIdAndStatutOrderByDateInscriptionAscIdDemandeAsc(Long vehiculeId,
                                                                                        StatutDemandeAttente statut);

    /** Offres d'un véhicule encore valides (calendrier des prix). */
    List<DemandeAttente> findByVehiculeIdAndStatutAndOffreExpireAAfter(Long vehiculeId, StatutDemandeAttente statut,
                                                                     LocalDateTime maintenant);

    List<DemandeAttente> findByStatutAndOffreExpireABefore(StatutDemandeAttente statut, LocalDateTime limite);

    List<DemandeAttente> findByStatutInAndDateDebutBefore(Collection<StatutDemandeAttente> statuts, LocalDate date);

    @Query("select distinct d.vehiculeId from DemandeAttente d where d.statut = :statut")
    List<Long> vehiculesAvecStatut(@Param("statut") StatutDemandeAttente statut);

    @Query("""
            select d from DemandeAttente d
            where (:vehiculeId is null or d.vehiculeId = :vehiculeId)
              and (:clientId is null or d.clientId = :clientId)
            order by d.dateInscription desc, d.idDemande desc
            """)
    List<DemandeAttente> rechercher(@Param("vehiculeId") Long vehiculeId, @Param("clientId") Long clientId);

    /** Une offre encore valide bloque-t-elle le véhicule sur [debut, fin] ? */
    @Query("""
            select count(d) > 0 from DemandeAttente d
            where d.vehiculeId = :vehiculeId
              and d.statut = com.driveaway.reservation.model.StatutDemandeAttente.OFFRE_ENVOYEE
              and d.offreExpireA > :maintenant
              and d.dateDebut <= :fin and d.dateFin >= :debut
            """)
    boolean existsOffreActive(@Param("vehiculeId") Long vehiculeId,
                              @Param("debut") LocalDate debut,
                              @Param("fin") LocalDate fin,
                              @Param("maintenant") LocalDateTime maintenant);

    /** Le client est-il déjà dans la file de ce véhicule pour une période qui chevauche ? */
    @Query("""
            select count(d) > 0 from DemandeAttente d
            where d.clientId = :clientId and d.vehiculeId = :vehiculeId
              and d.statut in :statuts
              and d.dateDebut <= :fin and d.dateFin >= :debut
            """)
    boolean existsDoublon(@Param("clientId") Long clientId,
                          @Param("vehiculeId") Long vehiculeId,
                          @Param("debut") LocalDate debut,
                          @Param("fin") LocalDate fin,
                          @Param("statuts") Collection<StatutDemandeAttente> statuts);
}
