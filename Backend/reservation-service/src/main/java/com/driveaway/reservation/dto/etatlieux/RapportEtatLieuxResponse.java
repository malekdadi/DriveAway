package com.driveaway.reservation.dto.etatlieux;

import com.driveaway.reservation.model.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** État des lieux : dommages trouvés par l'IA, montants, caution retenue et restituée. */
public record RapportEtatLieuxResponse(
        Long contratId,
        StatutEtatLieux statut,
        String remarque,
        List<Dommage> dommages,
        BigDecimal montantDommages,
        BigDecimal caution,
        BigDecimal retenueCaution,
        BigDecimal cautionRestituee,
        BigDecimal resteAPayer,
        int nombrePhotosDepart,
        int nombrePhotosRetour,
        LocalDateTime dateAnalyse
) {
    /** numero : à utiliser pour écarter le dommage (PATCH .../dommages/{numero}/ecarter). */
    public record Dommage(int numero, TypeDommage type, GraviteDommage gravite, String emplacement,
                          String description, Integer photoRetour, BigDecimal montant, boolean ecarte) {
    }

    public static RapportEtatLieuxResponse from(RapportEtatLieux r, BigDecimal caution) {
        List<Dommage> dommages = new ArrayList<>();
        for (int i = 0; i < r.getDommages().size(); i++) {
            DommageConstate d = r.getDommages().get(i);
            dommages.add(new Dommage(i + 1, d.getType(), d.getGravite(), d.getEmplacement(), d.getDescription(),
                    d.getPhotoRetour(), d.getMontant(), d.isEcarte()));
        }
        return new RapportEtatLieuxResponse(r.getContratId(), r.getStatut(), r.getRemarque(), dommages,
                r.getMontantDommages(), caution, r.getRetenueCaution(), caution.subtract(r.getRetenueCaution()),
                r.getResteAPayer(), r.getNombrePhotosDepart(), r.getNombrePhotosRetour(), r.getDateAnalyse());
    }
}
