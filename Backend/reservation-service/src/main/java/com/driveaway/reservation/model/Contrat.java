package com.driveaway.reservation.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "contrat")
@Getter
@Setter
@NoArgsConstructor
public class Contrat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_contrat")
    private Long idContrat;

    // 1 contrat maximum par réservation (UNIQUE)
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id", nullable = false, unique = true)
    private Reservation reservation;

    @Column(name = "numero_contrat", nullable = false, unique = true, length = 30)
    private String numeroContrat;

    /** Date et heure d'établissement du contrat (null pour les contrats créés avant l'ajout de cette colonne). */
    @Column(name = "date_creation")
    private LocalDateTime dateCreation;

    @Column(name = "date_signature")
    private LocalDate dateSignature;

    @Column(name = "date_debut_effective")
    private LocalDate dateDebutEffective;

    @Column(name = "date_fin_prevue", nullable = false)
    private LocalDate dateFinPrevue;

    @Column(name = "date_retour_effective")
    private LocalDate dateRetourEffective;

    @Column(name = "kilometrage_depart")
    private Integer kilometrageDepart;

    @Column(name = "kilometrage_retour")
    private Integer kilometrageRetour;

    @Column(name = "montant_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal montantTotal;

    @Column(name = "frais_retard", precision = 10, scale = 2)
    private BigDecimal fraisRetard = BigDecimal.ZERO;

    @Column(name = "montant_final", precision = 10, scale = 2)
    private BigDecimal montantFinal;

    @Column(name = "caution", nullable = false, precision = 10, scale = 2)
    private BigDecimal caution;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 20)
    private StatutContrat statut;

    // ---------- Signature électronique ----------

    /** Empreinte SHA-256 du code OTP en attente (le code lui-même n'est jamais stocké). */
    @Column(name = "signature_otp_hash", length = 64)
    private String signatureOtpHash;

    @Column(name = "signature_otp_expiration")
    private LocalDateTime signatureOtpExpiration;

    @Column(name = "signature_otp_tentatives")
    private Integer signatureOtpTentatives;

    /** Date et heure de la signature électronique (null = contrat pas encore signé). */
    @Column(name = "signature_date_heure")
    private LocalDateTime signatureDateHeure;

    /** Sceau : empreinte SHA-256 des conditions du contrat au moment de la signature (ou du dernier avenant). */
    @Column(name = "empreinte_signature", length = 64)
    private String empreinteSignature;

    /** Code aléatoire imprimé dans le QR code, qui permet de vérifier le contrat sans connaître son id. */
    @Column(name = "code_verification", length = 32, unique = true)
    private String codeVerification;

    /** 1 à la signature, +1 à chaque avenant (ex. prolongation) qui modifie les conditions scellées. */
    @Column(name = "version_contrat")
    private Integer versionContrat;

    /** Les conditions ont changé avant la signature : un code déjà envoyé ne doit plus pouvoir les signer. */
    public void annulerCodeSignature() {
        signatureOtpHash = null;
        signatureOtpExpiration = null;
        signatureOtpTentatives = null;
    }

    public boolean estSigne() {
        return signatureDateHeure != null;
    }
}
