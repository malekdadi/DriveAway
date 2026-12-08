package com.driveaway.reservation.service;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Exécute une action (appel Feign, message RabbitMQ) seulement après la validation
 * de la transaction en base : rien n'est envoyé aux autres services si l'opération échoue.
 */
final class ApresCommit {

    private ApresCommit() {
    }

    static void executer(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
