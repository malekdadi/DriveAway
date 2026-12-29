package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Dernier état des lieux d'un contrat : dommages, montant, retenue sur la caution. */
@Entity
@Table(name = "rapport_etat_lieux")
@Getter
@Setter
@NoArgsConstructor
public class RapportEtatLieux {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_rapport")
    private Long idRapport;

    @Column(name = "contrat_id", nullable = false, unique = true)
    private Long contratId;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 30)
    private StatutEtatLieux statut;

    @Column(name = "remarque", length = 1000)
    private String remarque;

    @ElementCollection
    @CollectionTable(name = "dommage_constate", joinColumns = @JoinColumn(name = "rapport_id"))
    @OrderColumn(name = "numero")
    private List<DommageConstate> dommages = new ArrayList<>();

    /** Somme des dommages non écartés. */
    @Column(name = "montant_dommages", nullable = false, precision = 10, scale = 2)
    private BigDecimal montantDommages = BigDecimal.ZERO;

    /** Partie payée par la caution : min(montant des dommages, caution). */
    @Column(name = "retenue_caution", nullable = false, precision = 10, scale = 2)
    private BigDecimal retenueCaution = BigDecimal.ZERO;

    /** Dommages au-delà de la caution, encore à payer par le client. */
    @Column(name = "reste_a_payer", nullable = false, precision = 10, scale = 2)
    private BigDecimal resteAPayer = BigDecimal.ZERO;

    @Column(name = "nombre_photos_depart", nullable = false)
    private int nombrePhotosDepart;

    @Column(name = "nombre_photos_retour", nullable = false)
    private int nombrePhotosRetour;

    @Column(name = "date_analyse", nullable = false)
    private LocalDateTime dateAnalyse;
}
