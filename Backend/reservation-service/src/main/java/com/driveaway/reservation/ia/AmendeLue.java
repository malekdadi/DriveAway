package com.driveaway.reservation.ia;

/** Informations recopiées d'un PV, telles qu'imprimées ; vide quand c'est absent. */
public record AmendeLue(boolean estUnPv, String numeroPv, String immatriculation, String dateInfraction,
                        String montant, String motif) {
}
