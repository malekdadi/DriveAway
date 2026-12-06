package com.driveaway.maintenance_service.service;

import com.driveaway.maintenance_service.domain.*;
import com.driveaway.maintenance_service.dto.TcoVehiculeDTO;
import com.driveaway.maintenance_service.repository.ImmobilisationRepository;
import com.driveaway.maintenance_service.repository.InterventionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MaintenanceServiceTest {

    @Mock private InterventionRepository   interventionRepository;
    @Mock private ImmobilisationRepository immobilisationRepository;
    @Mock private VidangeService           vidangeService;

    @InjectMocks
    private MaintenanceService maintenanceService;

    // ── calculerTcoVehicule ───────────────────────────────────────────────────

    @Test
    void calculerTcoVehicule_detecteSeuilReformeDepasse() {
        Intervention i1 = new Intervention(); i1.setCoutTotal(1800.0);
        Intervention i2 = new Intervention(); i2.setCoutTotal(1500.0);

        when(interventionRepository.findByVehiculeId(5L)).thenReturn(List.of(i1, i2));

        TcoVehiculeDTO tco = maintenanceService.calculerTcoVehicule(5L);

        assertThat(tco.getVehiculeId()).isEqualTo(5L);
        assertThat(tco.getTotalCoutEntretien()).isEqualTo(3300.0);
        assertThat(tco.getNombreInterventions()).isEqualTo(2);
        assertThat(tco.isSeuilReformeAtteint()).isTrue();
    }

    @Test
    void calculerTcoVehicule_enDessousDuSeuil() {
        Intervention i1 = new Intervention(); i1.setCoutTotal(500.0);

        when(interventionRepository.findByVehiculeId(2L)).thenReturn(List.of(i1));

        TcoVehiculeDTO tco = maintenanceService.calculerTcoVehicule(2L);

        assertThat(tco.isSeuilReformeAtteint()).isFalse();
        assertThat(tco.getRecommandation()).contains("bon état");
    }

    // ── detecterEntretienAutomatique (délégué à VidangeService) ──────────────

    @Test
    void detecterEntretienAutomatique_delegueVersVidangeService() {
        Intervention expected = new Intervention();
        expected.setId(22L);
        expected.setType(TypeIntervention.VIDANGE);

        when(vidangeService.detecterEntretienAutomatique(3L, 10200))
                .thenReturn(Optional.of(expected));

        Optional<Intervention> opt = maintenanceService.detecterEntretienAutomatique(3L, 10200);

        assertThat(opt).isPresent();
        assertThat(opt.get().getType()).isEqualTo(TypeIntervention.VIDANGE);
        verify(vidangeService).detecterEntretienAutomatique(3L, 10200);
    }

    @Test
    void detecterEntretienAutomatique_retourneVideSiKilometrageHorsSeuil() {
        when(vidangeService.detecterEntretienAutomatique(3L, 12500))
                .thenReturn(Optional.empty());

        Optional<Intervention> opt = maintenanceService.detecterEntretienAutomatique(3L, 12500);

        assertThat(opt).isEmpty();
    }
}
