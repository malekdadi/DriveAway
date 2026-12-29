package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Accident déclaré par un client pendant sa location. */
@Entity
@Table(name = "dossier_accident")
@Getter
@Setter
@NoArgsConstructor
public class DossierAccident {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_dossier")
    private Long idDossier;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contrat_id", nullable = false)
    private Contrat contrat;

    /** Voiture au moment de l'accident. */
    @Column(name = "vehicule_id", nullable = false)
    private Long vehiculeId;

    /** Texte du client, gardé tel quel : c'est la preuve en cas de désaccord. */
    @Column(name = "recit", nullable = false, length = 2000)
    private String recit;

    @Column(name = "date_accident", nullable = false)
    private LocalDate dateAccident;

    @Column(name = "lieu", nullable = false, length = 200)
    private String lieu;

    @ElementCollection
    @CollectionTable(name = "degat_accident", joinColumns = @JoinColumn(name = "dossier_id"))
    @OrderColumn(name = "numero")
    @Column(name = "degat", nullable = false, length = 150)
    private List<String> degats = new ArrayList<>();

    @Column(name = "blesses", nullable = false)
    private boolean blesses;

    @Column(name = "roulable", nullable = false)
    private boolean roulable;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 20)
    private StatutAccident statut = StatutAccident.OUVERT;

    @Column(name = "date_declaration", nullable = false)
    private LocalDateTime dateDeclaration;

    @Column(name = "date_cloture")
    private LocalDateTime dateCloture;
}
