package com.driveaway.maintenance_service.config;

import com.driveaway.maintenance_service.domain.Immobilisation;
import com.driveaway.maintenance_service.domain.Intervention;
import com.driveaway.maintenance_service.domain.PieceRechange;
import com.driveaway.maintenance_service.domain.StatutImmobilisation;
import com.driveaway.maintenance_service.domain.StatutIntervention;
import com.driveaway.maintenance_service.domain.TypeIntervention;
import com.driveaway.maintenance_service.repository.ImmobilisationRepository;
import com.driveaway.maintenance_service.repository.InterventionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.time.LocalDateTime;

/**
 * Jeu de données de démonstration chargé uniquement avec le profil "local"
 * afin que le tableau de bord, les filtres et le TCO soient immédiatement exploitables.
 */
@Configuration
@Profile("local")
public class LocalDataInitializer {

    private static final Logger log = LoggerFactory.getLogger(LocalDataInitializer.class);

    @Bean
    CommandLineRunner seedMaintenanceData(InterventionRepository interventionRepository,
                                          ImmobilisationRepository immobilisationRepository) {
        return args -> {
            if (interventionRepository.count() > 0) {
                return;
            }

            LocalDateTime now = LocalDateTime.now();

            // 1. Vidange terminée - Véhicule 1
            Intervention i1 = new Intervention();
            i1.setVehiculeId(1L);
            i1.setType(TypeIntervention.VIDANGE);
            i1.setStatut(StatutIntervention.TERMINEE);
            i1.setDateIntervention(now.minusDays(18));
            i1.setKilometrage(45000);
            i1.setGarageNom("Garage Express Charguia");
            i1.ajouterPiece(new PieceRechange("FLT-HUILE-01", "Filtre à huile", 1, 35.0));
            i1.ajouterPiece(new PieceRechange("HUI-MOT-5W40", "Huile moteur 5W40 (4L)", 1, 95.0));
            i1.setCoutTotal(130.0);
            interventionRepository.save(i1);

            // 2. Freins en cours - Véhicule 2 (avec immobilisation active)
            Intervention i2 = new Intervention();
            i2.setVehiculeId(2L);
            i2.setType(TypeIntervention.FREINS);
            i2.setStatut(StatutIntervention.EN_COURS);
            i2.setDateIntervention(now.minusDays(2));
            i2.setKilometrage(62300);
            i2.setGarageNom("Auto Service La Marsa");
            i2.ajouterPiece(new PieceRechange("PLQ-FRN-AV", "Jeu de plaquettes avant", 1, 180.0));
            i2.ajouterPiece(new PieceRechange("DSC-FRN-AV", "Disques de frein avant", 2, 210.0));
            i2.setCoutTotal(600.0);
            Intervention savedI2 = interventionRepository.save(i2);

            Immobilisation immo1 = new Immobilisation();
            immo1.setVehiculeId(2L);
            immo1.setInterventionId(savedI2.getId());
            immo1.setDateDebut(now.minusDays(2));
            immo1.setDateFinPrevue(now.plusDays(1));
            immo1.setStatut(StatutImmobilisation.ACTIVE);
            immo1.setMotif("Intervention FREINS — EN_COURS");
            immobilisationRepository.save(immo1);

            // 3. Moteur terminée (coût élevé pour tester le seuil réforme TCO ≥ 3000 DT) - Véhicule 3
            Intervention i3 = new Intervention();
            i3.setVehiculeId(3L);
            i3.setType(TypeIntervention.MOTEUR);
            i3.setStatut(StatutIntervention.TERMINEE);
            i3.setDateIntervention(now.minusDays(40));
            i3.setKilometrage(118000);
            i3.setGarageNom("Garage Mégauto");
            i3.ajouterPiece(new PieceRechange("KIT-DIST-03", "Kit distribution complet", 1, 950.0));
            i3.ajouterPiece(new PieceRechange("INJ-MOT-04", "Injecteurs moteur", 4, 520.0));
            i3.setCoutTotal(3030.0);
            interventionRepository.save(i3);

            // 4. Pneus terminée - Véhicule 3
            Intervention i4 = new Intervention();
            i4.setVehiculeId(3L);
            i4.setType(TypeIntervention.PNEUS);
            i4.setStatut(StatutIntervention.TERMINEE);
            i4.setDateIntervention(now.minusDays(10));
            i4.setKilometrage(120400);
            i4.setGarageNom("Centre Mécanique Ariana");
            i4.ajouterPiece(new PieceRechange("PN-MICH-17", "Pneu Michelin 225/45 R17", 2, 340.0));
            i4.setCoutTotal(680.0);
            interventionRepository.save(i4);

            // 5. Préventive planifiée - Véhicule 4 (avec immobilisation active)
            Intervention i5 = new Intervention();
            i5.setVehiculeId(4L);
            i5.setType(TypeIntervention.PREVENTIVE);
            i5.setStatut(StatutIntervention.PLANIFIEE);
            i5.setDateIntervention(now.plusDays(3));
            i5.setKilometrage(30000);
            i5.setGarageNom("Garage Express Charguia");
            i5.ajouterPiece(new PieceRechange("FLT-AIR-02", "Filtre à air", 1, 45.0));
            i5.setCoutTotal(245.0);
            Intervention savedI5 = interventionRepository.save(i5);

            Immobilisation immo2 = new Immobilisation();
            immo2.setVehiculeId(4L);
            immo2.setInterventionId(savedI5.getId());
            immo2.setDateDebut(now);
            immo2.setDateFinPrevue(now.plusDays(4));
            immo2.setStatut(StatutImmobilisation.ACTIVE);
            immo2.setMotif("Intervention PREVENTIVE — PLANIFIEE");
            immobilisationRepository.save(immo2);

            // 6. Ancienne immobilisation levée - Véhicule 1
            Immobilisation immo3 = new Immobilisation();
            immo3.setVehiculeId(1L);
            immo3.setInterventionId(i1.getId());
            immo3.setDateDebut(now.minusDays(19));
            immo3.setDateFinPrevue(now.minusDays(17));
            immo3.setStatut(StatutImmobilisation.LEVEE);
            immo3.setMotif("Intervention VIDANGE — TERMINEE");
            immobilisationRepository.save(immo3);

            log.info("[LOCAL] Données de démonstration chargées : {} interventions, {} immobilisations.",
                    interventionRepository.count(), immobilisationRepository.count());
        };
    }
}
