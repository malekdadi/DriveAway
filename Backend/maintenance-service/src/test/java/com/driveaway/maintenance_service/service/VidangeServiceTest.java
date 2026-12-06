package com.driveaway.maintenance_service.service;

import com.driveaway.maintenance_service.domain.*;
import com.driveaway.maintenance_service.producer.MaintenanceProducer;
import com.driveaway.maintenance_service.repository.ImmobilisationRepository;
import com.driveaway.maintenance_service.repository.InterventionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VidangeServiceTest {

    @Mock private InterventionRepository   interventionRepository;
    @Mock private ImmobilisationRepository immobilisationRepository;
    @Mock private MaintenanceProducer      maintenanceProducer;

    @InjectMocks
    private VidangeService vidangeService;

    @Test
    void detecter_creeInterventionEtImmobilisationQuandSeuilAtteint() {
        when(interventionRepository.save(any(Intervention.class))).thenAnswer(inv -> {
            Intervention i = inv.getArgument(0);
            i.setId(10L);
            return i;
        });
        when(immobilisationRepository.findByVehiculeIdAndStatut(1L, StatutImmobilisation.ACTIVE))
                .thenReturn(Optional.empty());
        when(immobilisationRepository.save(any(Immobilisation.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        Optional<Intervention> result = vidangeService.detecterEntretienAutomatique(1L, 10200);

        assertThat(result).isPresent();
        assertThat(result.get().getType()).isEqualTo(TypeIntervention.VIDANGE);
        assertThat(result.get().getStatut()).isEqualTo(StatutIntervention.PLANIFIEE);
        assertThat(result.get().getKilometrage()).isEqualTo(10200);
        // Vérifie que l'immobilisation a bien été créée
        verify(immobilisationRepository).save(any(Immobilisation.class));
        verify(maintenanceProducer).notifierImmobilisation(anyString());
    }

    @Test
    void detecter_necreePasImmobilisationSiDejaActive() {
        Immobilisation immoExistante = new Immobilisation();
        immoExistante.setId(5L);

        when(interventionRepository.save(any(Intervention.class))).thenAnswer(inv -> {
            Intervention i = inv.getArgument(0);
            i.setId(11L);
            return i;
        });
        when(immobilisationRepository.findByVehiculeIdAndStatut(1L, StatutImmobilisation.ACTIVE))
                .thenReturn(Optional.of(immoExistante));

        Optional<Intervention> result = vidangeService.detecterEntretienAutomatique(1L, 20000);

        // km=20000 → 20000 % 10000 = 0 < 500 → vidange déclenchée
        assertThat(result).isPresent();
        // Mais pas de nouvelle immobilisation car déjà active
        verify(immobilisationRepository, never()).save(any(Immobilisation.class));
    }

    @Test
    void detecter_retourneVideSiKilometrageHorsSeuil() {
        Optional<Intervention> result = vidangeService.detecterEntretienAutomatique(1L, 15000);

        // 15000 % 10000 = 5000 ≥ 500 → pas de vidange
        assertThat(result).isEmpty();
        verify(interventionRepository, never()).save(any());
        verify(maintenanceProducer, never()).notifierImmobilisation(anyString());
    }

    @Test
    void detecter_retourneVideSiKilometrageNull() {
        Optional<Intervention> result = vidangeService.detecterEntretienAutomatique(1L, null);

        assertThat(result).isEmpty();
        verify(interventionRepository, never()).save(any());
    }
}
