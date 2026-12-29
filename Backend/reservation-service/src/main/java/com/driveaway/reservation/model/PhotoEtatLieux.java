package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** Photo du véhicule prise au départ ou au retour (preuve de l'état des lieux, gardée avec le contrat). */
@Entity
@Table(name = "photo_etat_lieux",
        indexes = @Index(name = "idx_photo_etat_lieux_contrat", columnList = "contrat_id, moment"))
@Getter
@Setter
@NoArgsConstructor
public class PhotoEtatLieux {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_photo")
    private Long idPhoto;

    @Column(name = "contrat_id", nullable = false)
    private Long contratId;

    @Enumerated(EnumType.STRING)
    @Column(name = "moment", nullable = false, length = 10)
    private MomentEtatLieux moment;

    /** Nom du fichier, qui sert de libellé de vue (ex. avant-gauche.jpg). */
    @Column(name = "nom_fichier", nullable = false, length = 150)
    private String nomFichier;

    @Column(name = "media_type", nullable = false, length = 20)
    private String mediaType;

    @Lob
    @Column(name = "contenu", nullable = false, length = 5_000_000)
    private byte[] contenu;

    @Column(name = "taille_octets", nullable = false)
    private long tailleOctets;

    @Column(name = "date_prise", nullable = false)
    private LocalDateTime datePrise;
}
