package com.driveaway.reservation.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** Identité d'un conducteur supplémentaire (l'âge est vérifié à la date de début de la location). */
@Embeddable
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class ConducteurSupplementaire {

    @Column(name = "nom_complet", nullable = false, length = 100)
    private String nomComplet;

    @Column(name = "date_naissance", nullable = false)
    private LocalDate dateNaissance;

    @Column(name = "numero_permis", length = 40)
    private String numeroPermis;
}
