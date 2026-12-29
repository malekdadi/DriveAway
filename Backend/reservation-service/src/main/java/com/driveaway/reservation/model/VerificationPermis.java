package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Trace d'une vérification de permis par l'IA : ce qui a été lu et la décision prise.
 * La photo elle-même n'est pas conservée (donnée personnelle inutile une fois lue).
 */
@Entity
@Table(name = "verification_permis",
        indexes = @Index(name = "idx_verification_permis_reservation", columnList = "reservation_id"))
@Getter
@Setter
@NoArgsConstructor
public class VerificationPermis {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_verification")
    private Long idVerification;

    @Column(name = "reservation_id", nullable = false)
    private Long reservationId;

    /** null : permis du client qui a réservé ; sinon nom du conducteur supplémentaire déclaré. */
    @Column(name = "conducteur", length = 100)
    private String conducteur;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 30)
    private StatutVerificationPermis statut;

    /** Raisons du refus ou du contrôle manuel, séparées par " | ". */
    @Column(name = "motifs", length = 1000)
    private String motifs;

    @Column(name = "nom_lu", length = 150)
    private String nomLu;

    @Column(name = "date_naissance_lue")
    private LocalDate dateNaissanceLue;

    @Column(name = "date_delivrance_lue")
    private LocalDate dateDelivranceLue;

    @Column(name = "date_expiration_lue")
    private LocalDate dateExpirationLue;

    @Column(name = "numero_permis_lu", length = 40)
    private String numeroPermisLu;

    @Column(name = "categories_lues", length = 100)
    private String categoriesLues;

    @Column(name = "date_verification", nullable = false)
    private LocalDateTime dateVerification;
}
