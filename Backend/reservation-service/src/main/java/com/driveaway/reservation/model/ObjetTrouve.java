package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Objet trouvé par l'agence dans une de ses voitures. */
@Entity
@Table(name = "objet_trouve")
@Getter
@Setter
@NoArgsConstructor
public class ObjetTrouve {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_objet_trouve")
    private Long idObjetTrouve;

    @Column(name = "vehicule_id", nullable = false)
    private Long vehiculeId;

    @Column(name = "description", nullable = false, length = 500)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "categorie", nullable = false, length = 20)
    private CategorieObjet categorie;

    /** null : inconnue. */
    @Enumerated(EnumType.STRING)
    @Column(name = "couleur", length = 20)
    private CouleurObjet couleur;

    @Column(name = "date_trouve", nullable = false)
    private LocalDate dateTrouve;

    /** null : encore à l'agence. */
    @Column(name = "date_remise")
    private LocalDateTime dateRemise;

    /** Deux agents ne peuvent pas remettre le même objet à deux clients. */
    @Version
    private long version;
}
