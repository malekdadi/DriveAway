package com.driveaway.maintenance_service.service;

import com.driveaway.maintenance_service.domain.*;
import com.driveaway.maintenance_service.dto.*;
import com.driveaway.maintenance_service.repository.ImmobilisationRepository;
import com.driveaway.maintenance_service.repository.InterventionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Service transversal : dashboard, TCO, garages proches, et détection vidange.
 * N'a PAS de dépendance vers InterventionService → pas de cycle.
 */
@Service
@Transactional
public class MaintenanceService {

    private static final double SEUIL_REFORME_DT = 3000.0;

    private final InterventionRepository   interventionRepository;
    private final ImmobilisationRepository immobilisationRepository;
    private final VidangeService           vidangeService;

    public MaintenanceService(InterventionRepository interventionRepository,
                              ImmobilisationRepository immobilisationRepository,
                              VidangeService vidangeService) {
        this.interventionRepository   = interventionRepository;
        this.immobilisationRepository = immobilisationRepository;
        this.vidangeService           = vidangeService;
    }

    // ── Délégué vidange (conservé pour LocationConsumer) ─────────────────────

    public Optional<Intervention> detecterEntretienAutomatique(Long vehiculeId, Integer kmRetour) {
        return vidangeService.detecterEntretienAutomatique(vehiculeId, kmRetour);
    }

    // ── Dashboard ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public MaintenanceDashboardDTO getDashboard() {
        long total      = interventionRepository.count();
        long planifiees = interventionRepository.findByStatut(StatutIntervention.PLANIFIEE).size();
        long enCours    = interventionRepository.findByStatut(StatutIntervention.EN_COURS).size();
        long terminees  = interventionRepository.findByStatut(StatutIntervention.TERMINEE).size();
        double coutTotal = interventionRepository.findAll()
                .stream().mapToDouble(i -> i.getCoutTotal() != null ? i.getCoutTotal() : 0.0).sum();
        long immobilises = immobilisationRepository.findByStatut(StatutImmobilisation.ACTIVE).size();

        return new MaintenanceDashboardDTO(total, planifiees, enCours, terminees, coutTotal, immobilises);
    }

    // ── TCO par véhicule ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public TcoVehiculeDTO calculerTco(Long vehiculeId) {
        List<Intervention> interventions = interventionRepository.findByVehiculeId(vehiculeId);
        double totalCout = interventions.stream()
                .mapToDouble(i -> i.getCoutTotal() != null ? i.getCoutTotal() : 0.0)
                .sum();
        boolean seuilAtteint = totalCout >= SEUIL_REFORME_DT;
        String recommandation = seuilAtteint
                ? "⚠️ Coût total " + totalCout + " DT dépasse le seuil (" + SEUIL_REFORME_DT + " DT). Envisager le retrait."
                : "✅ Véhicule en bon état économique (" + totalCout + " DT / seuil " + SEUIL_REFORME_DT + " DT).";

        return new TcoVehiculeDTO(vehiculeId, totalCout, interventions.size(),
                SEUIL_REFORME_DT, seuilAtteint, recommandation);
    }

    /** Alias conservé pour compatibilité avec les tests existants. */
    @Transactional(readOnly = true)
    public TcoVehiculeDTO calculerTcoVehicule(Long vehiculeId) {
        return calculerTco(vehiculeId);
    }

    // ── Garages proches (données statiques de démonstration) ─────────────────

    @Transactional(readOnly = true)
    public List<GarageDistanceDTO> getGaragesProches() {
        return List.of(
                new GarageDistanceDTO("Garage Express Charguia", "Zone Industrielle Charguia, Tunis", 2.3,  7),
                new GarageDistanceDTO("Auto Service La Marsa",   "Avenue Habib Bourguiba, La Marsa",  5.1, 15),
                new GarageDistanceDTO("Centre Mécanique Ariana", "Avenue de la Banlieue, Ariana",     3.8, 11),
                new GarageDistanceDTO("Garage Mégauto",          "Route de Bizerte, Tunis",           6.0, 18)
        );
    }
}
