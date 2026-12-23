package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.MomentEtatLieux;
import com.driveaway.reservation.model.PhotoEtatLieux;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface PhotoEtatLieuxRepository extends JpaRepository<PhotoEtatLieux, Long> {

    List<PhotoEtatLieux> findByContratIdAndMomentOrderByIdPhotoAsc(Long contratId, MomentEtatLieux moment);

    long countByContratIdAndMoment(Long contratId, MomentEtatLieux moment);

    Optional<PhotoEtatLieux> findByIdPhotoAndContratId(Long idPhoto, Long contratId);

    /** Liste sans charger le contenu des images. */
    @Query("select new com.driveaway.reservation.repository.PhotoEtatLieuxRepository$InfoPhoto("
            + "p.idPhoto, p.moment, p.nomFichier, p.mediaType, p.tailleOctets, p.datePrise) "
            + "from PhotoEtatLieux p where p.contratId = :contratId order by p.moment, p.idPhoto")
    List<InfoPhoto> lister(Long contratId);

    record InfoPhoto(Long idPhoto, MomentEtatLieux moment, String nomFichier, String mediaType,
                     long tailleOctets, java.time.LocalDateTime datePrise) {
    }
}
