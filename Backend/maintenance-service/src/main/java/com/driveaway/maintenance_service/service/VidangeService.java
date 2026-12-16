package com.driveaway.maintenance_service.service;

import com.driveaway.maintenance_service.domain.*;
import com.driveaway.maintenance_service.producer.MaintenanceProducer;
import com.driveaway.maintenance_service.repository.ImmobilisationRepository;
import com.driveaway.maintenance_service.repository.InterventionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * Service isolé pour la détection automatique de vidange déclenchée par LocationConsumer.
 * Extrait de MaintenanceService pour éviter la dépendance circulaire
 * MaintenanceService ↔ InterventionService.
 */
@Service
@Transactional
public class VidangeService {

    private static final int INTERVALLE_VIDANGE_KM = 10_000;
    private static final int DELTA_VIDANGE_KM       = 500;

    private final InterventionRepository   interventionRepository;
    private final ImmobilisationRepository immobilisationRepository;
    private final MaintenanceProducer      maintenanceProducer;

    public VidangeService(InterventionRepository interventionRepository,
                          ImmobilisationRepository immobilisationRepository,
                          MaintenanceProducer maintenanceProducer) {
        this.interventionRepository   = interventionRepository;
        this.immobilisationRepository = immobilisationRepository;
        this.maintenanceProducer      = maintenanceProducer;
    }

    /**
     * Appelé par LocationConsumer à chaque retour de location.
     * Si le kilométrage est dans la fenêtre de vidange (km % 10 000 < 500) :
     *  - crée une Intervention VIDANGE PLANIFIEE
     *  - crée l'Immobilisation associée
     *  - envoie une notification RabbitMQ vehicule.immobilise
     */
    public Optional<Intervention> detecterEntretienAutomatique(Long vehiculeId, Integer kmRetour) {
        if (kmRetour == null || kmRetour % INTERVALLE_VIDANGE_KM >= DELTA_VIDANGE_KM) {
            return Optional.empty();
        }

        // 1. Créer l'intervention
        Intervention vidange = new Intervention();
        vidange.setVehiculeId(vehiculeId);
        vidange.setType(TypeIntervention.VIDANGE);
        vidange.setStatut(StatutIntervention.PLANIFIEE);
        vidange.setDateIntervention(LocalDateTime.now());
        vidange.setKilometrage(kmRetour);
        vidange.setCoutTotal(0.0);
        Intervention saved = interventionRepository.save(vidange);

        // 2. Créer l'immobilisation associée (si aucune déjà active)
        boolean dejaImmobilise = immobilisationRepository
                .findByVehiculeIdAndStatut(vehiculeId, StatutImmobilisation.ACTIVE)
                .isPresent();

        if (!dejaImmobilise) {
            Immobilisation immo = new Immobilisation();
            immo.setVehiculeId(vehiculeId);
            immo.setInterventionId(saved.getId());
            immo.setDateDebut(LocalDateTime.now());
            immo.setDateFinPrevue(LocalDateTime.now().plusDays(1));
            immo.setStatut(StatutImmobilisation.ACTIVE);
            immo.setMotif("Vidange automatique — " + kmRetour + " km");
            immobilisationRepository.save(immo);
        }

        // 3. Notifier RabbitMQ
        maintenanceProducer.notifierImmobilisation(
                "VIDANGE AUTOMATIQUE | Véhicule=" + vehiculeId + " | km=" + kmRetour);

        System.out.println("Vidange automatique planifiée pour le véhicule "
                + vehiculeId + " à " + kmRetour + " km.");

        return Optional.of(saved);
    }
}
