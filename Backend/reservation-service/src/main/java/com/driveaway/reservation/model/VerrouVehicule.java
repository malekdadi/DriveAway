package com.driveaway.reservation.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Une ligne par véhicule, verrouillée (SELECT ... FOR UPDATE) pendant qu'une transaction vérifie
 * puis modifie le planning de ce véhicule : deux clients qui réservent le même véhicule au même
 * moment passent l'un après l'autre, le second voit la réservation du premier.
 */
@Entity
@Table(name = "verrou_vehicule")
@Getter
@NoArgsConstructor
public class VerrouVehicule {

    @Id
    @Column(name = "vehicule_id")
    private Long vehiculeId;

    public VerrouVehicule(Long vehiculeId) {
        this.vehiculeId = vehiculeId;
    }
}
