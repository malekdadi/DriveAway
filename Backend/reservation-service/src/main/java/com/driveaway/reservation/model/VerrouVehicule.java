package com.driveaway.reservation.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Une ligne par véhicule, verrouillée pendant une réservation : deux demandes simultanées pour le même
 * véhicule passent l'une après l'autre, donc la seconde voit la première.
 */
@Entity
@Table(name = "verrou_vehicule")
@Getter
@NoArgsConstructor
public class VerrouVehicule {

    @Id
    @Column(name = "vehicule_id")
    private Long vehiculeId;
}
