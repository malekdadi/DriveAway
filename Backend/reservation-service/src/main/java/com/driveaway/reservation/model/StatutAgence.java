package com.driveaway.reservation.model;

/** Situation d'une agence vis-à-vis de ses besoins en véhicules sur l'horizon étudié. */
public enum StatutAgence {
    /** Plus de départs prévus que de véhicules disponibles : il faut lui amener des véhicules. */
    DEFICIT,
    /** Les véhicules disponibles couvrent les départs prévus. */
    EQUILIBRE,
    /** Beaucoup plus de véhicules que de départs prévus : des véhicules dorment sur le parking. */
    EXCEDENT
}
