package com.driveaway.maintenance_service.service;

import com.driveaway.maintenance_service.client.VehiculeClient;
import com.driveaway.maintenance_service.domain.*;
import com.driveaway.maintenance_service.dto.InterventionRequestDTO;
import com.driveaway.maintenance_service.dto.PieceRechangeDTO;
import com.driveaway.maintenance_service.dto.VehiculeDTO;
import com.driveaway.maintenance_service.exception.ResourceNotFoundException;
import com.driveaway.maintenance_service.producer.MaintenanceProducer;
import com.driveaway.maintenance_service.repository.ImmobilisationRepository;
import com.driveaway.maintenance_service.repository.InterventionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional
public class InterventionService {

    private final InterventionRepository interventionRepository;
    private final ImmobilisationRepository immobilisationRepository;
    private final MaintenanceProducer maintenanceProducer;
    private final VehiculeClient vehiculeClient;

    public InterventionService(InterventionRepository interventionRepository,
                               ImmobilisationRepository immobilisationRepository,
                               MaintenanceProducer maintenanceProducer) {
        this(interventionRepository, immobilisationRepository, maintenanceProducer, null);
    }

    @Autowired
    public InterventionService(InterventionRepository interventionRepository,
                               ImmobilisationRepository immobilisationRepository,
                               MaintenanceProducer maintenanceProducer,
                               VehiculeClient vehiculeClient) {
        this.interventionRepository = interventionRepository;
        this.immobilisationRepository = immobilisationRepository;
        this.maintenanceProducer = maintenanceProducer;
        this.vehiculeClient = vehiculeClient;
    }

    // ── Création ──────────────────────────────────────────────────────────────

    public Intervention creerIntervention(InterventionRequestDTO dto) {
        // Vérifier qu'il n'y a pas déjà une immobilisation active pour ce véhicule
        immobilisationRepository
                .findByVehiculeIdAndStatut(dto.getVehiculeId(), StatutImmobilisation.ACTIVE)
                .ifPresent(immo -> {
                    throw new IllegalStateException(
                            "Le véhicule " + dto.getVehiculeId() + " est déjà immobilisé (id=" + immo.getId() + ")");
                });

        // Vérification de l'existence du véhicule via OpenFeign (avec fallback Resilience4j)
        if (vehiculeClient != null) {
            VehiculeDTO vehicule = vehiculeClient.getVehiculeById(dto.getVehiculeId());
            if (vehicule == null || vehicule.idVehicule() == null) {
                throw new ResourceNotFoundException("Véhicule introuvable : id=" + dto.getVehiculeId());
            }
        }

        Intervention intervention = new Intervention();
        intervention.setVehiculeId(dto.getVehiculeId());
        intervention.setType(dto.getType());
        intervention.setStatut(dto.getStatut() != null ? dto.getStatut() : StatutIntervention.PLANIFIEE);
        intervention.setDateIntervention(
                dto.getDateIntervention() != null ? dto.getDateIntervention() : LocalDateTime.now());
        intervention.setKilometrage(dto.getKilometrage());
        intervention.setGarageNom(dto.getGarageNom());

        // Pièces de rechange
        double coutPieces = 0.0;
        if (dto.getPieces() != null) {
            for (PieceRechangeDTO p : dto.getPieces()) {
                PieceRechange piece = new PieceRechange(
                        p.getReference(), p.getDesignation(), p.getQuantite(), p.getPrixUnitaire());
                intervention.ajouterPiece(piece);
                coutPieces += p.getQuantite() * p.getPrixUnitaire();
            }
        }
        intervention.setCoutTotal(dto.getCoutTotal() != null ? dto.getCoutTotal() : coutPieces);

        Intervention saved = interventionRepository.save(intervention);

        // Immobilisation automatique si PLANIFIEE ou EN_COURS
        if (saved.getStatut() == StatutIntervention.PLANIFIEE
                || saved.getStatut() == StatutIntervention.EN_COURS) {
            creerImmobilisationAutomatique(saved);
        }

        return saved;
    }

    private void creerImmobilisationAutomatique(Intervention intervention) {
        Immobilisation immo = new Immobilisation();
        immo.setVehiculeId(intervention.getVehiculeId());
        immo.setInterventionId(intervention.getId());
        immo.setDateDebut(LocalDateTime.now());
        immo.setDateFinPrevue(LocalDateTime.now().plusDays(3));
        immo.setStatut(StatutImmobilisation.ACTIVE);
        immo.setMotif("Intervention " + intervention.getType() + " — " + intervention.getStatut());
        immobilisationRepository.save(immo);

        maintenanceProducer.notifierImmobilisation(
                "IMMOBILISATION AUTOMATIQUE | Véhicule=" + intervention.getVehiculeId()
                        + " | Type=" + intervention.getType()
                        + " | Intervention=" + intervention.getId());
    }

    // ── Lecture ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Intervention> listerToutes() {
        return interventionRepository.findAll();
    }

    @Transactional(readOnly = true)
    public Intervention trouverParId(Long id) {
        return interventionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Intervention non trouvée : id=" + id));
    }

    @Transactional(readOnly = true)
    public List<Intervention> parVehicule(Long vehiculeId) {
        return interventionRepository.findByVehiculeId(vehiculeId);
    }

    @Transactional(readOnly = true)
    public List<Intervention> parStatut(StatutIntervention statut) {
        return interventionRepository.findByStatut(statut);
    }

    @Transactional(readOnly = true)
    public Page<Intervention> rechercherMultiCriteres(Long vehiculeId, StatutIntervention statut,
                                                       TypeIntervention type, Pageable pageable) {
        return interventionRepository.rechercherMultiCriteres(vehiculeId, statut, type, pageable);
    }

    // ── Mise à jour ───────────────────────────────────────────────────────────

    public Intervention mettreAJour(Long id, InterventionRequestDTO dto) {
        Intervention intervention = trouverParId(id);
        StatutIntervention ancienStatut = intervention.getStatut();

        if (dto.getType() != null) intervention.setType(dto.getType());
        if (dto.getStatut() != null) intervention.setStatut(dto.getStatut());
        if (dto.getDateIntervention() != null) intervention.setDateIntervention(dto.getDateIntervention());
        if (dto.getKilometrage() != null) intervention.setKilometrage(dto.getKilometrage());
        if (dto.getCoutTotal() != null) intervention.setCoutTotal(dto.getCoutTotal());
        if (dto.getGarageNom() != null) intervention.setGarageNom(dto.getGarageNom());

        Intervention saved = interventionRepository.save(intervention);

        // Levée d'immobilisation si TERMINEE ou ANNULEE
        StatutIntervention nouveauStatut = saved.getStatut();
        if ((nouveauStatut == StatutIntervention.TERMINEE || nouveauStatut == StatutIntervention.ANNULEE)
                && ancienStatut != nouveauStatut) {
            immobilisationRepository
                    .findByVehiculeIdAndStatut(saved.getVehiculeId(), StatutImmobilisation.ACTIVE)
                    .ifPresent(immo -> {
                        immo.setStatut(StatutImmobilisation.LEVEE);
                        immobilisationRepository.save(immo);
                        String releaseMessage = "REMISE EN SERVICE | Véhicule=" + saved.getVehiculeId()
                                + " | Intervention=" + saved.getId()
                                + " | Statut=" + nouveauStatut;
                        maintenanceProducer.notifierImmobilisation(releaseMessage);
                        maintenanceProducer.notifierUtilisateur(releaseMessage);
                    });
        }

        return saved;
    }

    // ── Suppression ───────────────────────────────────────────────────────────

    public void supprimer(Long id) {
        Intervention intervention = trouverParId(id);
        interventionRepository.delete(intervention);
    }
}
