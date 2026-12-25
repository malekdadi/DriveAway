package com.driveaway.reservation.dto.attente;

import com.driveaway.reservation.model.DemandeAttente;
import com.driveaway.reservation.model.StatutDemandeAttente;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * @param position rang dans la file du véhicule (1 = premier servi), null si la demande n'est plus EN_ATTENTE
 * @param propositions voitures semblables proposées par l'agence, de la plus ancienne à la plus récente
 */
public record DemandeAttenteResponse(
        Long idDemande,
        Long clientId,
        Long vehiculeId,
        Long agenceRetraitId,
        Long agenceRetourId,
        LocalDate dateDebut,
        LocalDate dateFin,
        BigDecimal prixJournalier,
        StatutDemandeAttente statut,
        Integer position,
        LocalDateTime dateInscription,
        LocalDateTime dateOffre,
        LocalDateTime offreExpireA,
        Long reservationId,
        List<PropositionResponse> propositions
) {
    public static DemandeAttenteResponse from(DemandeAttente d, Integer position,
                                              List<PropositionResponse> propositions) {
        return new DemandeAttenteResponse(d.getIdDemande(), d.getClientId(), d.getVehiculeId(),
                d.getAgenceRetraitId(), d.getAgenceRetourId(), d.getDateDebut(), d.getDateFin(),
                d.getPrixJournalier(), d.getStatut(), position, d.getDateInscription(), d.getDateOffre(),
                d.getOffreExpireA(), d.getReservationId(), propositions);
    }
}
