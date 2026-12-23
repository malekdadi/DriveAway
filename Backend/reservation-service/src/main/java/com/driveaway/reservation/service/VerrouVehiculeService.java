package com.driveaway.reservation.service;

import com.driveaway.reservation.model.VerrouVehicule;
import com.driveaway.reservation.repository.VerrouVehiculeRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sérialise les opérations qui vérifient puis modifient le planning d'un véhicule
 * (création, modification, prolongation, surclassement, offre de liste d'attente).
 * <p>
 * À appeler <b>dans</b> la transaction de l'opération, avant de vérifier la disponibilité :
 * le verrou est gardé jusqu'au commit. Les services qui l'utilisent sont en READ_COMMITTED,
 * pour que les lectures faites après le verrou voient les réservations validées entre-temps.
 */
@Service
public class VerrouVehiculeService {

    private final VerrouVehiculeRepository repository;
    private final TransactionTemplate nouvelleTransaction;

    public VerrouVehiculeService(VerrouVehiculeRepository repository, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.nouvelleTransaction = new TransactionTemplate(transactionManager);
        this.nouvelleTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void verrouiller(Long vehiculeId) {
        if (!repository.existsById(vehiculeId)) {
            // La ligne est créée une seule fois par véhicule, dans sa propre transaction :
            // si deux requêtes la créent en même temps, la seconde échoue ici sans annuler l'opération.
            try {
                nouvelleTransaction.executeWithoutResult(s -> repository.saveAndFlush(new VerrouVehicule(vehiculeId)));
            } catch (DataIntegrityViolationException dejaCree) {
                // créée par une autre requête : rien à faire
            }
        }
        repository.verrouiller(vehiculeId);
    }
}
