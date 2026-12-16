package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Inscription d'un client en liste d'attente sur un véhicule déjà réservé pour la période voulue.
 * Contient tout ce qu'il faut pour créer la réservation si le client accepte l'offre.
 */
@Entity
@Table(name = "demande_attente", indexes = @Index(name = "idx_attente_vehicule_statut", columnList = "vehicule_id, statut"))
@Getter
@Setter
@NoArgsConstructor
public class DemandeAttente {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_demande")
    private Long idDemande;

    @Column(name = "client_id", nullable = false)
    private Long clientId;

    @Column(name = "vehicule_id", nullable = false)
    private Long vehiculeId;

    @Column(name = "agence_retrait_id", nullable = false)
    private Long agenceRetraitId;

    @Column(name = "agence_retour_id", nullable = false)
    private Long agenceRetourId;

    @Column(name = "date_debut", nullable = false)
    private LocalDate dateDebut;

    @Column(name = "date_fin", nullable = false)
    private LocalDate dateFin;

    @Column(name = "prix_journalier", nullable = false, precision = 10, scale = 2)
    private BigDecimal prixJournalier;

    /** Ordre d'arrivée dans la file (premier inscrit = premier servi). */
    @Column(name = "date_inscription", nullable = false, updatable = false)
    private LocalDateTime dateInscription;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 20)
    private StatutDemandeAttente statut;

    @Column(name = "date_offre")
    private LocalDateTime dateOffre;

    /** Fin de validité de l'offre : après, elle passe au suivant. */
    @Column(name = "offre_expire_a")
    private LocalDateTime offreExpireA;

    /** Réservation créée quand le client accepte l'offre. */
    @Column(name = "reservation_id")
    private Long reservationId;

    @PrePersist
    void onCreate() {
        if (dateInscription == null) {
            dateInscription = LocalDateTime.now();
        }
        if (statut == null) {
            statut = StatutDemandeAttente.EN_ATTENTE;
        }
    }
}
