package com.driveaway.reservation.dto.accident;

import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.DossierAccident;
import com.driveaway.reservation.model.StatutAccident;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record DossierAccidentResponse(
        Long idDossier,
        String numero,
        Long reservationId,
        String numeroContrat,
        Long clientId,
        Long vehiculeId,
        LocalDate dateAccident,
        String lieu,
        List<String> degats,
        boolean blesses,
        boolean roulable,
        String recit,
        StatutAccident statut,
        LocalDateTime dateDeclaration,
        LocalDateTime dateCloture
) {
    public static DossierAccidentResponse from(DossierAccident d) {
        Contrat c = d.getContrat();
        return new DossierAccidentResponse(d.getIdDossier(),
                "ACC-%d-%06d".formatted(d.getDateDeclaration().getYear(), d.getIdDossier()),
                c.getReservation().getIdReservation(), c.getNumeroContrat(), c.getReservation().getClientId(),
                d.getVehiculeId(), d.getDateAccident(), d.getLieu(), List.copyOf(d.getDegats()), d.isBlesses(),
                d.isRoulable(), d.getRecit(), d.getStatut(), d.getDateDeclaration(), d.getDateCloture());
    }
}
