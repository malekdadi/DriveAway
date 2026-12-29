package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

/** Objet qu'un client dit avoir oublié dans la voiture de son contrat. */
@Entity
@Table(name = "objet_perdu")
@Getter
@Setter
@NoArgsConstructor
public class ObjetPerdu {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_objet_perdu")
    private Long idObjetPerdu;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contrat_id", nullable = false)
    private Contrat contrat;

    /** Voiture du contrat au moment de la déclaration. */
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

    @Column(name = "date_declaration", nullable = false)
    private LocalDateTime dateDeclaration;

    /** Objet rendu au client ; null : toujours recherché. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "objet_trouve_id")
    private ObjetTrouve objetRendu;

    /** Objets trouvés que l'agence a contrôlés : ce n'est pas celui du client. */
    @ElementCollection
    @CollectionTable(name = "objet_perdu_ecarte", joinColumns = @JoinColumn(name = "objet_perdu_id"))
    @Column(name = "objet_trouve_id", nullable = false)
    private Set<Long> ecartes = new HashSet<>();

    @Version
    private long version;
}
