package com.driveaway.reservation.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Active les tâches planifiées (expiration, rappels, retards, liste d'attente, surclassement, transferts).
 * Désactivées dans les tests (driveaway.planification.active=false) : sinon une tâche qui se déclenche
 * pendant un test (ex. toutes les heures à la demie) peut modifier les données ou appeler les faux services.
 * Les tests appellent directement les méthodes planifiées quand ils en ont besoin.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "driveaway.planification.active", havingValue = "true", matchIfMissing = true)
public class PlanificationConfig {
}
