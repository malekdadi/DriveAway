package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "reservation")
@Getter
@Setter
@NoArgsConstructor
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_reservation")
    private Long idReservation;

    // Références logiques vers les autres microservices (pas de FK)
    @Column(name = "client_id", nullable = false)
    private Long clientId;

    @Column(name = "vehicule_id", nullable = false)
    private Long vehiculeId;

    @Column(name = "agence_retrait_id", nullable = false)
    private Long agenceRetraitId;

    @Column(name = "agence_retour_id", nullable = false)
    private Long agenceRetourId;

    @Column(name = "point_retrait_id")
    private Long pointRetraitId;

    @Column(name = "point_retour_id")
    private Long pointRetourId;

    @Column(name = "date_reservation", nullable = false, updatable = false)
    private LocalDateTime dateReservation;

    @Column(name = "date_debut", nullable = false)
    private LocalDate dateDebut;

    @Column(name = "date_fin", nullable = false)
    private LocalDate dateFin;

    @Column(name = "prix_journalier", nullable = false, precision = 10, scale = 2)
    private BigDecimal prixJournalier;

    @Column(name = "montant_estime", nullable = false, precision = 10, scale = 2)
    private BigDecimal montantEstime;

    /**
     * Frais d'aller simple (agence de retour différente de l'agence de retrait), déjà inclus dans montant_estime.
     * Négatif = bonus accordé parce que le client ramène le véhicule dans une agence en déficit.
     */
    @Column(name = "frais_aller_simple", precision = 10, scale = 2)
    private BigDecimal fraisAllerSimple;

    /** Total des options (GPS, siège bébé...), déjà inclus dans montant_estime (null = aucune option). */
    @Column(name = "montant_options", precision = 10, scale = 2)
    private BigDecimal montantOptions;

    /** Frais retenus lors de l'annulation (null tant que la réservation n'est pas annulée). */
    @Column(name = "frais_annulation", precision = 10, scale = 2)
    private BigDecimal fraisAnnulation;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 20)
    private StatutReservation statut;

    /** Origine de l'annulation (null tant que la réservation n'est pas annulée). */
    @Enumerated(EnumType.STRING)
    @Column(name = "motif_annulation", length = 20)
    private MotifAnnulation motifAnnulation;

    /** Moment de l'annulation ou du refus : prouve si elle a eu lieu plus ou moins de 48 h avant le départ. */
    @Column(name = "date_annulation")
    private LocalDateTime dateAnnulation;

    /**
     * Véhicule réservé à l'origine, avant un remplacement / surclassement (null si jamais remplacé).
     * Reste le premier véhicule même après plusieurs remplacements.
     */
    @Column(name = "vehicule_id_initial")
    private Long vehiculeIdInitial;

    /** Date du dernier remplacement / surclassement (null si jamais remplacé). */
    @Column(name = "date_surclassement")
    private LocalDateTime dateSurclassement;

    @PrePersist
    void onCreate() {
        if (dateReservation == null) {
            dateReservation = LocalDateTime.now();
        }
        if (statut == null) {
            statut = StatutReservation.EN_ATTENTE;
        }
    }
}
