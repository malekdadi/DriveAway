package com.driveaway.reservation.service;

import com.driveaway.reservation.config.SignatureProperties;
import com.driveaway.reservation.dto.ContratResponse;
import com.driveaway.reservation.dto.signature.DemandeSignatureResponse;
import com.driveaway.reservation.dto.signature.VerificationContratResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.messaging.ReservationProducer;
import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutContrat;
import com.driveaway.reservation.repository.ContratRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;

/**
 * Signature électronique des contrats :
 * <ol>
 *   <li>le client demande un code à 6 chiffres (OTP), valable quelques minutes ;</li>
 *   <li>il le saisit : le contrat est signé et <b>scellé</b> par une empreinte HMAC-SHA256 de ses conditions
 *       (clé secrète du serveur : modifier la base ne suffit pas pour fabriquer un sceau valide) ;</li>
 *   <li>le PDF porte un QR code ; en le scannant, on recalcule l'empreinte à partir des données enregistrées :
 *       si elle ne correspond plus au sceau, le contrat a été modifié après la signature.</li>
 * </ol>
 */
@Service
@Transactional
public class SignatureService {

    private static final Logger log = LoggerFactory.getLogger(SignatureService.class);

    /** Caractères du code de vérification : sans 0/O ni 1/I/L, pour pouvoir le recopier à la main. */
    private static final String ALPHABET_CODE = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int LONGUEUR_CODE_VERIFICATION = 16;
    static final String ALGORITHME_HMAC = "HMAC-SHA256";

    private final SecureRandom random = new SecureRandom();
    private final ContratRepository contratRepository;
    private final ReservationProducer reservationProducer;
    private final SignatureProperties props;
    private final VerificationPermisService verificationPermis;

    public SignatureService(ContratRepository contratRepository, ReservationProducer reservationProducer,
                            SignatureProperties props, VerificationPermisService verificationPermis) {
        this.contratRepository = contratRepository;
        this.reservationProducer = reservationProducer;
        this.props = props;
        this.verificationPermis = verificationPermis;
        if (props.cleSceau() == null || props.cleSceau().isBlank()) {
            throw new IllegalStateException("driveaway.signature.cle-sceau est vide : définissez SIGNATURE_CLE_SCEAU");
        }
    }

    // ---------- 1. Demande du code ----------

    public DemandeSignatureResponse demanderCode(Long contratId) {
        Contrat c = trouver(contratId);
        if (c.estSigne()) {
            throw new ConflictException("Le contrat " + c.getNumeroContrat() + " est déjà signé");
        }
        if (c.getStatut() != StatutContrat.EN_COURS) {
            throw new ConflictException("Le contrat est " + c.getStatut() + " : il ne peut plus être signé");
        }
        verificationPermis.exigerPermisClientValide(c.getReservation().getIdReservation());
        // Un nouveau code remet le compteur d'essais à zéro : on limite donc la fréquence des demandes
        if (c.getSignatureOtpHash() != null && c.getSignatureOtpExpiration() != null) {
            LocalDateTime emisLe = c.getSignatureOtpExpiration().minusMinutes(props.dureeValiditeCodeMinutes());
            LocalDateTime prochainCodePossible = emisLe.plusSeconds(props.delaiEntreCodesSecondes());
            if (LocalDateTime.now().isBefore(prochainCodePossible)) {
                throw new ConflictException("Un code vient d'être envoyé : attendez "
                        + props.delaiEntreCodesSecondes() + " secondes avant d'en demander un nouveau");
            }
        }

        String code = "%06d".formatted(random.nextInt(1_000_000));
        LocalDateTime expireA = LocalDateTime.now().plusMinutes(props.dureeValiditeCodeMinutes())
                .truncatedTo(ChronoUnit.SECONDS);
        c.setSignatureOtpHash(hacherCode(c.getIdContrat(), code));   // un nouveau code remplace l'ancien
        c.setSignatureOtpExpiration(expireA);
        c.setSignatureOtpTentatives(0);

        Long clientId = c.getReservation().getClientId();
        String numero = c.getNumeroContrat();
        ApresCommit.executer(() -> reservationProducer.publierCodeSignature(contratId, numero, clientId, code, expireA));

        return new DemandeSignatureResponse(contratId, numero, expireA, props.tentativesMax(),
                "Un code à 6 chiffres a été envoyé au client. Il est valable "
                        + props.dureeValiditeCodeMinutes() + " minutes.",
                props.afficherCodeDemo() ? code : null);
    }

    // ---------- 2. Signature avec le code ----------

    /**
     * Un code faux fait échouer la requête (400) mais le compteur de tentatives doit quand même être
     * enregistré : la transaction n'est donc pas annulée pour BadRequestException.
     */
    @Transactional(noRollbackFor = BadRequestException.class)
    public ContratResponse signer(Long contratId, String code) {
        Contrat c = trouver(contratId);
        if (c.estSigne()) {
            throw new ConflictException("Le contrat " + c.getNumeroContrat() + " est déjà signé");
        }
        if (c.getStatut() != StatutContrat.EN_COURS) {
            throw new ConflictException("Le contrat est " + c.getStatut() + " : il ne peut plus être signé");
        }
        if (c.getSignatureOtpHash() == null) {
            throw new ConflictException("Aucun code en attente : demandez d'abord un code de signature");
        }
        if (LocalDateTime.now().isAfter(c.getSignatureOtpExpiration())) {
            c.annulerCodeSignature();
            throw new ConflictException("Le code a expiré : demandez-en un nouveau");
        }
        if (c.getSignatureOtpTentatives() >= props.tentativesMax()) {
            c.annulerCodeSignature();
            throw new ConflictException("Trop de tentatives : demandez un nouveau code");
        }

        boolean correct = MessageDigest.isEqual(   // comparaison en temps constant
                hacherCode(c.getIdContrat(), code).getBytes(StandardCharsets.UTF_8),
                c.getSignatureOtpHash().getBytes(StandardCharsets.UTF_8));
        if (!correct) {
            int tentatives = c.getSignatureOtpTentatives() + 1;
            c.setSignatureOtpTentatives(tentatives);
            int restantes = props.tentativesMax() - tentatives;
            if (restantes <= 0) {
                c.annulerCodeSignature();
                throw new BadRequestException("Code incorrect. Plus aucune tentative : demandez un nouveau code");
            }
            throw new BadRequestException("Code incorrect. Tentative(s) restante(s) : " + restantes);
        }

        // Signature + sceau
        c.annulerCodeSignature();
        LocalDateTime maintenant = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);  // précision de la base
        c.setSignatureDateHeure(maintenant);
        c.setDateSignature(maintenant.toLocalDate());
        c.setVersionContrat(1);
        c.setCodeVerification(nouveauCodeVerification());
        c.setAlgorithmeSceau(ALGORITHME_HMAC);
        c.setEmpreinteSignature(calculerEmpreinte(c, props.cleSceau()));

        String url = urlVerification(c);
        Long clientId = c.getReservation().getClientId();
        String numero = c.getNumeroContrat();
        ApresCommit.executer(() -> reservationProducer.publierContratSigne(contratId, numero, clientId, maintenant, url));
        log.info("Contrat {} signé électroniquement", numero);
        return ContratResponse.from(c);
    }

    // ---------- 3. Vérification (QR code) ----------

    @Transactional(readOnly = true)
    public VerificationContratResponse verifier(String codeVerification) {
        Contrat c = contratRepository.findByCodeVerification(codeVerification)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Aucun contrat DriveAway ne correspond à ce code : document non reconnu"));
        Reservation r = c.getReservation();

        String attendue = ALGORITHME_HMAC.equals(c.getAlgorithmeSceau())
                ? calculerEmpreinte(c, props.cleSceau())
                : calculerEmpreinteAncienne(c);   // contrat scellé avant l'introduction de la clé
        boolean authentique = MessageDigest.isEqual(
                attendue.getBytes(StandardCharsets.UTF_8),
                c.getEmpreinteSignature().getBytes(StandardCharsets.UTF_8));
        String message = authentique
                ? "Contrat authentique : ses conditions n'ont pas été modifiées depuis la signature. "
                  + "Vérifiez qu'elles correspondent au document présenté."
                : "ATTENTION : les données de ce contrat ne correspondent plus à celles qui ont été signées. "
                  + "Le contrat a été modifié après la signature.";
        if (!authentique) {
            log.warn("Sceau invalide pour le contrat {} : modification après signature", c.getNumeroContrat());
        }
        return new VerificationContratResponse(authentique, authentique ? "AUTHENTIQUE" : "MODIFIE", message,
                c.getNumeroContrat(), c.getVersionContrat(), c.getSignatureDateHeure(), r.getClientId(),
                r.getVehiculeId(), r.getDateDebut(), c.getDateFinPrevue(), c.getMontantTotal(), c.getCaution(),
                c.getEmpreinteSignature());
    }

    // ---------- Avenant ----------

    /**
     * Une modification autorisée par DriveAway (ex. prolongation) change les conditions signées :
     * elle devient un avenant, avec un numéro de version et un nouveau sceau.
     */
    public void sceller(Contrat c) {
        if (!c.estSigne()) {
            return;
        }
        c.setVersionContrat(c.getVersionContrat() + 1);
        c.setAlgorithmeSceau(ALGORITHME_HMAC);
        c.setEmpreinteSignature(calculerEmpreinte(c, props.cleSceau()));
        log.info("Contrat {} : avenant n° {} scellé", c.getNumeroContrat(), c.getVersionContrat());
    }

    public String urlVerification(Contrat c) {
        return props.urlVerification() + c.getCodeVerification();
    }

    // ---------- Calculs (static pour les tests unitaires) ----------

    /**
     * Sceau : HMAC-SHA256 (clé secrète) du texte canonique des conditions signées, en hexadécimal (64 caractères).
     * Changer un seul de ces éléments (montant, caution, dates, véhicule...) change complètement l'empreinte,
     * et sans la clé on ne peut pas recalculer une empreinte valide.
     */
    static String calculerEmpreinte(Contrat c, String cle) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(cle.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(conditions(c).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 indisponible", e);
        }
    }

    /** Ancien sceau (simple SHA-256, sans clé) : uniquement pour vérifier les contrats signés avant la clé. */
    static String calculerEmpreinteAncienne(Contrat c) {
        return sha256(conditions(c));
    }

    /** Texte canonique des conditions signées. */
    static String conditions(Contrat c) {
        Reservation r = c.getReservation();
        return String.join("|",
                "DRIVEAWAY-CONTRAT",
                "numero=" + c.getNumeroContrat(),
                "version=" + c.getVersionContrat(),
                "reservation=" + r.getIdReservation(),
                "client=" + r.getClientId(),
                "vehicule=" + r.getVehiculeId(),
                "agenceRetrait=" + r.getAgenceRetraitId(),
                "agenceRetour=" + r.getAgenceRetourId(),
                "debut=" + r.getDateDebut(),
                "finPrevue=" + c.getDateFinPrevue(),
                "prixJournalier=" + montant(r.getPrixJournalier()),
                "montantTotal=" + montant(c.getMontantTotal()),
                "caution=" + montant(c.getCaution()),
                "signeLe=" + c.getSignatureDateHeure());
    }

    /** Le code est haché avec l'id du contrat : le même code ne donne pas la même empreinte sur deux contrats. */
    static String hacherCode(Long contratId, String code) {
        return sha256("OTP|" + contratId + "|" + code);
    }

    static String sha256(String texte) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(texte.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponible", e);
        }
    }

    private static String montant(BigDecimal m) {
        return m == null ? "null" : m.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    // ---------- Helpers ----------

    private String nouveauCodeVerification() {
        StringBuilder sb = new StringBuilder(LONGUEUR_CODE_VERIFICATION);
        for (int i = 0; i < LONGUEUR_CODE_VERIFICATION; i++) {
            sb.append(ALPHABET_CODE.charAt(random.nextInt(ALPHABET_CODE.length())));
        }
        return sb.toString();
    }

    private Contrat trouver(Long id) {
        return contratRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Contrat introuvable : " + id));
    }
}
