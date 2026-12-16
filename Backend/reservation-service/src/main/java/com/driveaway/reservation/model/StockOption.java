package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Nombre d'exemplaires d'un équipement possédés par une agence (le stock appartient à l'agence de retrait). */
@Entity
@Table(name = "stock_option",
        uniqueConstraints = @UniqueConstraint(name = "uk_stock_option_agence", columnNames = {"option_id", "agence_id"}))
@Getter
@Setter
@NoArgsConstructor
public class StockOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_stock")
    private Long idStock;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "option_id", nullable = false)
    private OptionLocation option;

    @Column(name = "agence_id", nullable = false)
    private Long agenceId;

    @Column(name = "quantite", nullable = false)
    private int quantite;
}
