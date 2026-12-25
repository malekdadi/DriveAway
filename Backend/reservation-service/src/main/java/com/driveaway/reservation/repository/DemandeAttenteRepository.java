package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.DemandeAttente;
import com.driveaway.reservation.model.StatutDemandeAttente;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DemandeAttenteRepository extends JpaRepository<DemandeAttente, Long> {

    /** Demande relue et verrouillée : deux réponses simultanées passent l'une après l'autre. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DemandeAttente d where d.idDemande = :id")
    Optional<DemandeAttente> verrouiller(@Param("id") Long id);

    /** Même file que ci-dessous, verrouillée pendant l'envoi des offres. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select d from DemandeAttente d
            where d.vehiculeId = :vehiculeId
              and d.statut = com.driveaway.reservation.model.StatutDemandeAttente.EN_ATTENTE
            order by d.dateInscription, d.idDemande
            """)
    List<DemandeAttente> verrouillerFile(@Param("vehiculeId") Long vehiculeId);

    /** File d'un véhicule, dans l'ordre d'arrivée (FIFO). */
    List<DemandeAttente> findByVehiculeIdAndStatutOrderByDateInscriptionAscIdDemandeAsc(Long vehiculeId,
                                                                                        StatutDemandeAttente statut);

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

    /**
     * Demandes pour lesquelles le véhicule est bloqué sur [debut, fin] : offre en cours sur la voiture
     * demandée, ou voiture proposée à la place d'une autre (PropositionVehicule) et encore sans réponse.
     */
    @Query("""
            select d from DemandeAttente d
            where d.dateDebut <= :fin and d.dateFin >= :debut
              and ((d.vehiculeId = :vehiculeId
                    and d.statut = com.driveaway.reservation.model.StatutDemandeAttente.OFFRE_ENVOYEE
                    and d.offreExpireA > :maintenant)
                or exists (select p.idProposition from PropositionVehicule p
                    where p.demandeId = d.idDemande and p.vehiculeId = :vehiculeId
                      and p.statut = com.driveaway.reservation.model.StatutProposition.ENVOYEE
                      and p.expireA > :maintenant))
            """)
    List<DemandeAttente> findBloquantVehicule(@Param("vehiculeId") Long vehiculeId,
                                              @Param("debut") LocalDate debut,
                                              @Param("fin") LocalDate fin,
                                              @Param("maintenant") LocalDateTime maintenant);

    /** Une offre ou une proposition encore valide bloque-t-elle le véhicule sur [debut, fin] ? */
    default boolean existsOffreActive(Long vehiculeId, LocalDate debut, LocalDate fin, LocalDateTime maintenant) {
        return !findBloquantVehicule(vehiculeId, debut, fin, maintenant).isEmpty();
    }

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
