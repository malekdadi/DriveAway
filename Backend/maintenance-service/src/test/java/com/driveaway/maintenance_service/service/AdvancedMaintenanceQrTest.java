package com.driveaway.maintenance_service.service;

import com.driveaway.maintenance_service.client.VehiculeClient;
import com.driveaway.maintenance_service.domain.*;
import com.driveaway.maintenance_service.producer.MaintenanceProducer;
import com.driveaway.maintenance_service.repository.*;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdvancedMaintenanceQrTest {

    @Test
    void qrContainsReadableVehicleMaintenanceDetailsWithoutAUrl() throws Exception {
        MaintenancePlanRepository plans = mock(MaintenancePlanRepository.class);
        MaintenanceAlertRepository alerts = mock(MaintenanceAlertRepository.class);
        QuoteRepository quotes = mock(QuoteRepository.class);
        InterventionRepository interventions = mock(InterventionRepository.class);
        ImmobilisationRepository immobilisations = mock(ImmobilisationRepository.class);
        VehiculeClient vehicles = mock(VehiculeClient.class);
        MaintenanceProducer producer = mock(MaintenanceProducer.class);

        Intervention intervention = new Intervention();
        intervention.setId(42L);
        intervention.setVehiculeId(7L);
        intervention.setType(TypeIntervention.VIDANGE);
        intervention.setStatut(StatutIntervention.TERMINEE);
        intervention.setDateIntervention(LocalDateTime.of(2026, 5, 10, 9, 30));
        intervention.setKilometrage(25000);
        intervention.setGarageNom("Garage Central");
        intervention.setCoutTotal(180.0);
        intervention.ajouterPiece(new PieceRechange("F-10", "Filtre huile", 1, 25.0));

        Immobilisation immobilisation = new Immobilisation();
        immobilisation.setId(12L);
        immobilisation.setVehiculeId(7L);
        immobilisation.setInterventionId(42L);
        immobilisation.setStatut(StatutImmobilisation.ACTIVE);
        immobilisation.setMotif("Attente piece");
        immobilisation.setDateDebut(LocalDateTime.of(2026, 5, 10, 10, 0));

        MaintenanceAlert alert = new MaintenanceAlert();
        alert.setId(18L);
        alert.setVehiculeId(7L);
        alert.setOperation("Vidange");
        alert.setTypeAlerte("MAINTENANCE_BIENTOT");
        alert.setPriorite("MOYENNE");
        alert.setMessage("Vidange à prévoir");
        alert.setCurrentKm(25000);
        alert.setNextKm(25500);
        alert.setRetardKm(0);

        when(interventions.findByVehiculeId(7L)).thenReturn(List.of(intervention));
        when(immobilisations.findByVehiculeId(7L)).thenReturn(List.of(immobilisation));
        when(alerts.findByVehiculeIdAndResolvedFalse(7L)).thenReturn(List.of(alert));

        AdvancedMaintenanceService service = new AdvancedMaintenanceService(
                plans, alerts, quotes, interventions, immobilisations, vehicles, producer);
        byte[] png = service.qrCode(7L);

        var image = ImageIO.read(new ByteArrayInputStream(png));
        String decoded = new MultiFormatReader().decode(
                new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(image)))).getText();

        assertTrue(decoded.contains("DRIVEAWAY - CARNET DE SANTE"));
        assertTrue(decoded.contains("Garage Central"));
        assertTrue(decoded.contains("Filtre huile"));
        assertTrue(decoded.contains("Attente piece"));
        assertTrue(decoded.contains("Vidange à prévoir"));
        assertFalse(decoded.contains("http://"));
        assertFalse(decoded.contains("https://"));
    }
}
