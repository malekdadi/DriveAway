package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Un nouveau dommage trouvé par l'IA, avec son prix d'après la grille. L'agent peut l'écarter. */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DommageConstate {

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private TypeDommage type;

    @Enumerated(EnumType.STRING)
    @Column(name = "gravite", nullable = false, length = 10)
    private GraviteDommage gravite;

    @Column(name = "emplacement", length = 150)
    private String emplacement;

    @Column(name = "description", length = 500)
    private String description;

    /** Numéro de la photo de retour où le dommage se voit (1 = première photo). */
    @Column(name = "photo_retour")
    private Integer photoRetour;

    @Column(name = "montant", nullable = false, precision = 10, scale = 2)
    private BigDecimal montant;

    /** true : l'agent a jugé que ce n'était pas un vrai dommage (erreur de l'IA) ; il n'est pas facturé. */
    @Column(name = "ecarte", nullable = false)
    private boolean ecarte;
}
