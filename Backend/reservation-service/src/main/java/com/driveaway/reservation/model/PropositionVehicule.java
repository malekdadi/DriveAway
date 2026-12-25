package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Voiture semblable proposée par l'agence à un client en attente, aux dates de sa demande. */
@Entity
@Table(name = "proposition_vehicule", indexes = {
        @Index(name = "idx_proposition_demande", columnList = "demande_id"),
        @Index(name = "idx_proposition_vehicule_statut", columnList = "vehicule_id, statut")})
@Getter
@Setter
@NoArgsConstructor
public class PropositionVehicule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_proposition")
    private Long idProposition;

    @Column(name = "demande_id", nullable = false, updatable = false)
    private Long demandeId;

    @Column(name = "vehicule_id", nullable = false, updatable = false)
    private Long vehiculeId;

    /** Prix de la voiture proposée, montré au client avant qu'il accepte. */
    @Column(name = "prix_journalier", nullable = false, precision = 10, scale = 2)
    private BigDecimal prixJournalier;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 20)
    private StatutProposition statut;

    @Column(name = "date_envoi", nullable = false, updatable = false)
    private LocalDateTime dateEnvoi;

    @Column(name = "expire_a", nullable = false)
    private LocalDateTime expireA;

    public boolean estActive(LocalDateTime maintenant) {
        return statut == StatutProposition.ENVOYEE && expireA.isAfter(maintenant);
    }
}
