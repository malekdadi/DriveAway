package com.driveaway.maintenance_service.service;

import com.driveaway.maintenance_service.domain.Immobilisation;
import com.driveaway.maintenance_service.domain.StatutImmobilisation;
import com.driveaway.maintenance_service.exception.ResourceNotFoundException;
import com.driveaway.maintenance_service.producer.MaintenanceProducer;
import com.driveaway.maintenance_service.repository.ImmobilisationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Service
@Transactional
public class ImmobilisationService {

    private final ImmobilisationRepository immobilisationRepository;
    private final MaintenanceProducer maintenanceProducer;

    public ImmobilisationService(ImmobilisationRepository immobilisationRepository,
                                 MaintenanceProducer maintenanceProducer) {
        this.immobilisationRepository = immobilisationRepository;
        this.maintenanceProducer = maintenanceProducer;
    }

    // ── Création manuelle ─────────────────────────────────────────────────────

    public Immobilisation creer(Long vehiculeId, String motif, LocalDateTime dateFinPrevue) {
        // 409 si le véhicule est déjà immobilisé
        immobilisationRepository
                .findByVehiculeIdAndStatut(vehiculeId, StatutImmobilisation.ACTIVE)
                .ifPresent(immo -> {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Le véhicule " + vehiculeId + " est déjà immobilisé (id=" + immo.getId() + ")");
                });

        Immobilisation immo = new Immobilisation();
        immo.setVehiculeId(vehiculeId);
        immo.setDateDebut(LocalDateTime.now());
        immo.setDateFinPrevue(dateFinPrevue != null ? dateFinPrevue : LocalDateTime.now().plusDays(3));
        immo.setStatut(StatutImmobilisation.ACTIVE);
        immo.setMotif(motif);

        Immobilisation saved = immobilisationRepository.save(immo);

        maintenanceProducer.notifierImmobilisation(
                "IMMOBILISATION MANUELLE | Véhicule=" + vehiculeId + " | Motif=" + motif);

        return saved;
    }

    // ── Lecture ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Immobilisation> listerToutes() {
        return immobilisationRepository.findAll();
    }

    @Transactional(readOnly = true)
    public Immobilisation trouverParId(Long id) {
        return immobilisationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Immobilisation non trouvée : id=" + id));
    }

    @Transactional(readOnly = true)
    public List<Immobilisation> parVehicule(Long vehiculeId) {
        return immobilisationRepository.findByVehiculeId(vehiculeId);
    }

    @Transactional(readOnly = true)
    public List<Immobilisation> parStatut(StatutImmobilisation statut) {
        return immobilisationRepository.findByStatut(statut);
    }

    // ── Levée d'immobilisation ────────────────────────────────────────────────

    public Immobilisation lever(Long id) {
        Immobilisation immo = trouverParId(id);

        if (immo.getStatut() == StatutImmobilisation.LEVEE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "L'immobilisation " + id + " est déjà levée");
        }

        immo.setStatut(StatutImmobilisation.LEVEE);
        Immobilisation saved = immobilisationRepository.save(immo);

        maintenanceProducer.notifierUtilisateur(
                "REMISE EN SERVICE | Véhicule=" + immo.getVehiculeId()
                        + " | Immobilisation=" + id);

        return saved;
    }

    // ── Suppression ───────────────────────────────────────────────────────────

    public void supprimer(Long id) {
        Immobilisation immo = trouverParId(id);
        immobilisationRepository.delete(immo);
    }
}
