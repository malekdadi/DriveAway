package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Option choisie pour une réservation. Le prix (journalier et plafond) est copié au moment du choix :
 * un changement du catalogue ne modifie pas les réservations existantes.
 */
@Entity
@Table(name = "reservation_option",
        indexes = @Index(name = "idx_reservation_option_option", columnList = "option_id"))
@Getter
@Setter
@NoArgsConstructor
public class ReservationOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_reservation_option")
    private Long idReservationOption;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "reservation_id", nullable = false)
    private Reservation reservation;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "option_id", nullable = false)
    private OptionLocation option;

    @Column(name = "quantite", nullable = false)
    private int quantite;

    @Column(name = "prix_journalier", nullable = false, precision = 10, scale = 2)
    private BigDecimal prixJournalier;

    @Column(name = "plafond", precision = 10, scale = 2)
    private BigDecimal plafond;

    /** prix pour toute la location, toutes unités comprises. */
    @Column(name = "montant", nullable = false, precision = 10, scale = 2)
    private BigDecimal montant;

    @ElementCollection
    @CollectionTable(name = "reservation_option_conducteur",
            joinColumns = @JoinColumn(name = "reservation_option_id"))
    private List<ConducteurSupplementaire> conducteurs = new ArrayList<>();
}
