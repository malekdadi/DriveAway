package com.driveaway.reservation.dto.etatlieux;

import com.driveaway.reservation.model.MomentEtatLieux;
import com.driveaway.reservation.repository.PhotoEtatLieuxRepository.InfoPhoto;

import java.time.LocalDateTime;

/** Photo d'état des lieux, sans son contenu (à télécharger par l'URL donnée). */
public record PhotoEtatLieuxResponse(Long idPhoto, MomentEtatLieux moment, String nomFichier, String mediaType,
                                     long tailleOctets, LocalDateTime datePrise, String url) {
    public static PhotoEtatLieuxResponse from(Long contratId, InfoPhoto p) {
        return new PhotoEtatLieuxResponse(p.idPhoto(), p.moment(), p.nomFichier(), p.mediaType(), p.tailleOctets(),
                p.datePrise(), "/api/reservations/contrats/" + contratId + "/etat-des-lieux/photos/" + p.idPhoto());
    }
}
