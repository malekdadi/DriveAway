package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Option / équipement du catalogue (GPS, siège bébé, conducteur supplémentaire, assurance...).
 * Le prix est par jour et par unité ; le plafond limite le prix d'une unité sur toute la location.
 */
@Entity
@Table(name = "option_location")
@Getter
@Setter
@NoArgsConstructor
public class OptionLocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_option")
    private Long idOption;

    /** Code unique, par exemple SIEGE_BEBE. */
    @Column(name = "code", nullable = false, unique = true, length = 40)
    private String code;

    @Column(name = "libelle", nullable = false, length = 100)
    private String libelle;

    @Column(name = "prix_journalier", nullable = false, precision = 10, scale = 2)
    private BigDecimal prixJournalier;

    /** Prix maximal d'une unité pour toute la location (null = pas de plafond). */
    @Column(name = "plafond", precision = 10, scale = 2)
    private BigDecimal plafond;

    /** Nombre maximal d'unités dans une même réservation. */
    @Column(name = "quantite_max", nullable = false)
    private int quantiteMax;

    /** true = équipement physique dont le stock est compté par agence (GPS, siège bébé). */
    @Column(name = "stock_limite", nullable = false)
    private boolean stockLimite;

    /** true = chaque unité est une personne dont il faut l'identité et l'âge (conducteur supplémentaire). */
    @Column(name = "conducteur_requis", nullable = false)
    private boolean conducteurRequis;

    @Column(name = "actif", nullable = false)
    private boolean actif = true;

    public OptionLocation(String code, String libelle, String prixJournalier, String plafond,
                          int quantiteMax, boolean stockLimite, boolean conducteurRequis) {
        this.code = code;
        this.libelle = libelle;
        this.prixJournalier = new BigDecimal(prixJournalier);
        this.plafond = plafond == null ? null : new BigDecimal(plafond);
        this.quantiteMax = quantiteMax;
        this.stockLimite = stockLimite;
        this.conducteurRequis = conducteurRequis;
        this.actif = true;
    }
}
