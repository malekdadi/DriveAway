package com.driveaway.reservation.dto;

import com.driveaway.reservation.model.MotifAnnulation;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutReservation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record ReservationResponse(
        Long idReservation,
        Long clientId,
        Long vehiculeId,
        Long agenceRetraitId,
        Long agenceRetourId,
        LocalDateTime dateReservation,
        LocalDate dateDebut,
        LocalDate dateFin,
        BigDecimal prixJournalier,
        BigDecimal montantEstime,
        BigDecimal fraisAllerSimple,
        /** Total des options, déjà inclus dans montantEstime (null = aucune option). */
        BigDecimal montantOptions,
        BigDecimal fraisAnnulation,
        MotifAnnulation motifAnnulation,
        /** Moment de l'annulation ou du refus (null pour les annulations antérieures à ce champ). */
        LocalDateTime dateAnnulation,
        StatutReservation statut,
        /** Véhicule réservé à l'origine si la réservation a été surclassée / réaffectée, sinon null. */
        Long vehiculeIdInitial,
        LocalDateTime dateSurclassement,
        Long pointRetraitId,
        Long pointRetourId
) {
    public ReservationResponse(
            Long idReservation, Long clientId, Long vehiculeId, Long agenceRetraitId, Long agenceRetourId,
            LocalDateTime dateReservation, LocalDate dateDebut, LocalDate dateFin, BigDecimal prixJournalier,
            BigDecimal montantEstime, BigDecimal fraisAllerSimple, BigDecimal montantOptions, BigDecimal fraisAnnulation,
            MotifAnnulation motifAnnulation, LocalDateTime dateAnnulation, StatutReservation statut,
            Long vehiculeIdInitial, LocalDateTime dateSurclassement) {
        this(idReservation, clientId, vehiculeId, agenceRetraitId, agenceRetourId, dateReservation, dateDebut, dateFin,
                prixJournalier, montantEstime, fraisAllerSimple, montantOptions, fraisAnnulation, motifAnnulation,
                dateAnnulation, statut, vehiculeIdInitial, dateSurclassement, null, null);
    }

    public static ReservationResponse from(Reservation r) {
        return new ReservationResponse(
                r.getIdReservation(), r.getClientId(), r.getVehiculeId(),
                r.getAgenceRetraitId(), r.getAgenceRetourId(), r.getDateReservation(),
                r.getDateDebut(), r.getDateFin(), r.getPrixJournalier(),
                r.getMontantEstime(), r.getFraisAllerSimple(), r.getMontantOptions(), r.getFraisAnnulation(), r.getMotifAnnulation(), r.getDateAnnulation(), r.getStatut(),
                r.getVehiculeIdInitial(), r.getDateSurclassement(),
                r.getPointRetraitId(), r.getPointRetourId());
    }
}
