package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** Avis d'infraction reçu par l'agence pour une de ses voitures. */
@Entity
@Table(name = "amende")
@Getter
@Setter
@NoArgsConstructor
public class Amende {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_amende")
    private Long idAmende;

    @Column(name = "numero_pv", nullable = false, length = 50)
    private String numeroPv;

    /** Numéro sans espaces ni tirets : le même PV n'est jamais facturé deux fois. */
    @Column(name = "cle_pv", nullable = false, unique = true, length = 50)
    private String clePv;

    /** Location en cours le jour de l'infraction ; null : à la charge de l'agence. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "contrat_id")
    private Contrat contrat;

    @Column(name = "vehicule_id", nullable = false)
    private Long vehiculeId;

    @Column(name = "immatriculation", nullable = false, length = 30)
    private String immatriculation;

    @Column(name = "date_infraction", nullable = false)
    private LocalDate dateInfraction;

    @Column(name = "motif", length = 200)
    private String motif;

    @Column(name = "montant", nullable = false, precision = 10, scale = 2)
    private BigDecimal montant;

    @Column(name = "frais_dossier", nullable = false, precision = 10, scale = 2)
    private BigDecimal fraisDossier;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 20)
    private StatutAmende statut;

    @Column(name = "date_enregistrement", nullable = false)
    private LocalDateTime dateEnregistrement;

    @Column(name = "date_paiement")
    private LocalDateTime datePaiement;
}
