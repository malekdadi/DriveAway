package com.driveaway.reservation.dto;

import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.StatutContrat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record ContratResponse(
        Long idContrat,
        Long reservationId,
        Long clientId,
        Long vehiculeId,
        String numeroContrat,
        LocalDateTime dateCreation,
        LocalDate dateSignature,
        LocalDate dateDebutEffective,
        LocalDate dateFinPrevue,
        LocalDate dateRetourEffective,
        Integer kilometrageDepart,
        Integer kilometrageRetour,
        Integer kilometrageParcouru,   // champ calculé (non stocké en base)
        BigDecimal montantTotal,
        BigDecimal fraisRetard,
        BigDecimal montantFinal,
        BigDecimal caution,
        StatutContrat statut,
        boolean signe,
        LocalDateTime signeLe,
        Integer versionContrat,
        String codeVerification,
        BigDecimal fraisDommages,      // état des lieux par photos (null tant qu'il n'est pas fait)
        BigDecimal cautionRetenue,
        BigDecimal cautionRestituee    // champ calculé : caution − caution retenue
) {
    public static ContratResponse from(Contrat c) {
        return new ContratResponse(
                c.getIdContrat(), c.getReservation().getIdReservation(),
                c.getReservation().getClientId(), c.getReservation().getVehiculeId(), c.getNumeroContrat(),
                c.getDateCreation(), c.getDateSignature(), c.getDateDebutEffective(), c.getDateFinPrevue(),
                c.getDateRetourEffective(), c.getKilometrageDepart(), c.getKilometrageRetour(),
                calculerKilometrageParcouru(c.getKilometrageDepart(), c.getKilometrageRetour()),
                c.getMontantTotal(), c.getFraisRetard(), c.getMontantFinal(),
                c.getCaution(), c.getStatut(),
                c.estSigne(), c.getSignatureDateHeure(), c.getVersionContrat(), c.getCodeVerification(),
                c.getFraisDommages(), c.getCautionRetenue(),
                c.getCautionRetenue() == null || c.getCaution() == null ? null
                        : c.getCaution().subtract(c.getCautionRetenue()));
    }

    /**
     * Kilométrage parcouru = kilométrage retour − kilométrage départ.
     * Renvoie null tant que le départ ou le retour n'est pas encore enregistré.
     */
    static Integer calculerKilometrageParcouru(Integer depart, Integer retour) {
        if (depart == null || retour == null) {
            return null;
        }
        return retour - depart;
    }
}