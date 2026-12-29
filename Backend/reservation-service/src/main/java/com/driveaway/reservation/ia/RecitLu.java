package com.driveaway.reservation.ia;

import java.util.List;

/** Ce que l'IA a recopié du récit d'un accident ; vide quand ce n'est pas écrit. */
public record RecitLu(String quand, String lieu, List<String> degats) {
}
