package com.driveaway.reservation.service;

import com.driveaway.reservation.client.UserClient;
import com.driveaway.reservation.config.IaProperties;
import com.driveaway.reservation.config.OptionsProperties;
import com.driveaway.reservation.dto.permis.VerificationPermisResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.exception.ServiceIndisponibleException;
import com.driveaway.reservation.ia.LecteurPermis;
import com.driveaway.reservation.ia.LecturePermisImpossibleException;
import com.driveaway.reservation.ia.PermisLu;
import com.driveaway.reservation.messaging.ReservationProducer;
import com.driveaway.reservation.model.*;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.ReservationOptionRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import com.driveaway.reservation.repository.VerificationPermisRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Vérification automatique du permis de conduire.
 * <ol>
 *   <li>L'IA (Claude) <b>lit</b> la photo : nom, date de naissance, dates de délivrance et d'expiration, numéro.</li>
 *   <li>Ce service <b>décide</b>, avec des règles écrites dans le code (testables, explicables) :
 *     <ul>
 *       <li>le nom lu correspond au client (ou au conducteur supplémentaire déclaré) ;</li>
 *       <li>la date de naissance et le numéro correspondent à ceux déclarés (s'ils l'ont été) ;</li>
 *       <li>le permis est délivré avant le début et n'expire pas avant la fin de la location ;</li>
 *       <li>le conducteur a l'âge minimum (21 ans, comme pour les conducteurs supplémentaires) au début.</li>
 *     </ul></li>
 * </ol>
 * Personne d'autre ne décide : l'agence consulte seulement le résultat. Photo ou information illisible : REFUSE,
 * le client envoie une autre photo. Règle non respectée (expiré, trop jeune, autre nom) : la réservation passe
 * REFUSEE et aucun contrat n'est possible (si driveaway.ia.permis-obligatoire=true). IA ou compte client indisponible : 503, rien n'est enregistré, le client réessaie.
 */
@Service
@Transactional
public class VerificationPermisService {

    private static final Logger log = LoggerFactory.getLogger(VerificationPermisService.class);
    private static final Set<String> FORMATS_ACCEPTES = Set.of("image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif");

    static final String AUTRE_PHOTO = "Envoyez une autre photo, nette et entière";

    private final LecteurPermis lecteur;
    private final VerificationPermisRepository verificationRepository;
    private final ReservationRepository reservationRepository;
    private final ReservationOptionRepository reservationOptionRepository;
    private final UserClient userClient;
    private final OptionsProperties optionsProps;
    private final IaProperties iaProps;
    private final ContratRepository contratRepository;
    private final ReservationProducer reservationProducer;
    private final ApplicationEventPublisher evenementsInternes;

    public VerificationPermisService(LecteurPermis lecteur, VerificationPermisRepository verificationRepository,
                                     ReservationRepository reservationRepository,
                                     ReservationOptionRepository reservationOptionRepository,
                                     UserClient userClient, OptionsProperties optionsProps, IaProperties iaProps,
                                     ContratRepository contratRepository, ReservationProducer reservationProducer,
                                     ApplicationEventPublisher evenementsInternes) {
        this.lecteur = lecteur;
        this.verificationRepository = verificationRepository;
        this.reservationRepository = reservationRepository;
        this.reservationOptionRepository = reservationOptionRepository;
        this.userClient = userClient;
        this.optionsProps = optionsProps;
        this.iaProps = iaProps;
        this.contratRepository = contratRepository;
        this.reservationProducer = reservationProducer;
        this.evenementsInternes = evenementsInternes;
    }

    /**
     * @param conducteur null : permis du client qui a réservé ; sinon nom d'un conducteur supplémentaire
     *                   déjà déclaré dans les options de la réservation
     */
    public VerificationPermisResponse verifier(Long reservationId, String conducteur, byte[] image, String mediaType) {
        Reservation r = reservationRepository.findById(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Réservation introuvable : " + reservationId));
        if (r.getStatut() != StatutReservation.EN_ATTENTE && r.getStatut() != StatutReservation.CONFIRMEE) {
            throw new ConflictException("Réservation " + r.getStatut() + " : vérification du permis inutile");
        }
        verifierImage(image, mediaType);
        String nomConducteur = conducteur == null || conducteur.isBlank() ? null : conducteur.trim();
        Attendu attendu = nomConducteur == null ? attenduClient(r) : attenduConducteur(r, nomConducteur);

        if (attendu.nomComplet() == null) {
            // Avant l'appel à l'IA : sans nom à comparer, la lecture ne servirait à rien
            throw new ServiceIndisponibleException("Votre compte client ne peut pas être lu pour le moment, donc votre "
                    + "permis ne peut pas être vérifié. Réessayez dans quelques minutes.");
        }

        Decision decision;
        try {
            PermisLu lu = lecteur.lire(image, mediaType.toLowerCase());
            decision = decider(lu, attendu, r.getDateDebut(), r.getDateFin(), optionsProps.ageMinimumConducteur());
        } catch (LecturePermisImpossibleException e) {
            log.warn("Permis de la réservation {} non vérifié : {}", reservationId, e.getMessage());
            throw new ServiceIndisponibleException("La vérification du permis par l'IA est indisponible pour le moment. "
                    + "Réessayez dans quelques minutes.");
        }

        VerificationPermis v = new VerificationPermis();
        v.setReservationId(reservationId);
        v.setConducteur(nomConducteur);
        v.setStatut(decision.statut());
        v.setMotifs(decision.motifs().isEmpty() ? null : tronquer(String.join(" | ", decision.motifs()), 1000));
        v.setDateVerification(LocalDateTime.now());
        if (decision.lu() != null) {
            PermisLu lu = decision.lu();
            v.setNomLu(tronquer(vide(lu.nomComplet()), 150));
            v.setDateNaissanceLue(decision.dateNaissance());
            v.setDateDelivranceLue(decision.dateDelivrance());
            v.setDateExpirationLue(decision.dateExpiration());
            v.setNumeroPermisLu(tronquer(vide(lu.numeroPermis()), 40));
            v.setCategoriesLues(lu.categories() == null || lu.categories().isEmpty() ? null
                    : tronquer(String.join(", ", lu.categories()), 100));
        }
        verificationRepository.save(v);
        if (nomConducteur == null && decision.definitif() && iaProps.permisObligatoire()) {
            refuserReservation(r);
        }
        log.info("Permis vérifié pour la réservation {} : {}", reservationId, v.getStatut());
        return VerificationPermisResponse.from(v);
    }

    @Transactional(readOnly = true)
    public List<VerificationPermisResponse> lister(Long reservationId) {
        if (!reservationRepository.existsById(reservationId)) {
            throw new ResourceNotFoundException("Réservation introuvable : " + reservationId);
        }
        return verificationRepository.findByReservationIdOrderByDateVerificationDescIdVerificationDesc(reservationId)
                .stream().map(VerificationPermisResponse::from).toList();
    }

    /** Permis refusé : rien ne se signe, la réservation reste visible (REFUSEE) et la voiture redevient libre. */
    private void refuserReservation(Reservation r) {
        Optional<Contrat> contrat = contratRepository.findByReservationIdReservation(r.getIdReservation());
        if (contrat.map(c -> c.getKilometrageDepart() != null).orElse(false)
                || permisClientValide(r.getIdReservation())) {
            return;   // voiture déjà partie, ou permis déjà validé : la réservation continue
        }
        contrat.ifPresent(c -> {
            c.annulerCodeSignature();
            c.setStatut(StatutContrat.RESILIE);
        });
        r.setStatut(StatutReservation.REFUSEE);
        r.setDateAnnulation(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS));
        r.setFraisAnnulation(BigDecimal.ZERO.setScale(2));
        reservationRepository.save(r);
        Long vehiculeId = r.getVehiculeId();
        ApresCommit.executer(() -> {
            reservationProducer.publierReservationAnnulee(r);   // pour les autres services : la voiture est libérée
            evenementsInternes.publishEvent(new VehiculeLibereEvent(vehiculeId));
        });
    }

    private boolean permisClientValide(Long reservationId) {
        return verificationRepository.existsByReservationIdAndConducteurIsNullAndStatut(
                reservationId, StatutVerificationPermis.VALIDE);
    }

    /** Avant le contrat, la signature et le départ (si driveaway.ia.permis-obligatoire=true). */
    @Transactional(readOnly = true)
    public void exigerPermisClientValide(Long reservationId) {
        if (iaProps.permisObligatoire()
                && !permisClientValide(reservationId)) {
            throw new ConflictException("Le permis du client doit d'abord être validé : "
                    + "le contrat se prépare juste après");
        }
    }

    // =====================================================================
    // Identité attendue
    // =====================================================================

    /** Ce qui est déjà connu du titulaire : nom (obligatoire pour décider), naissance et numéro (facultatifs). */
    record Attendu(String nomComplet, LocalDate dateNaissance, String numeroPermis) {
    }

    private Attendu attenduConducteur(Reservation r, String nom) {
        return reservationOptionRepository
                .findByReservationIdReservationOrderByIdReservationOptionAsc(r.getIdReservation()).stream()
                .flatMap(ligne -> ligne.getConducteurs().stream())
                .filter(c -> memeNom(c.getNomComplet(), nom))
                .findFirst()
                .map(c -> new Attendu(c.getNomComplet(), c.getDateNaissance(), c.getNumeroPermis()))
                .orElseThrow(() -> new BadRequestException("Aucun conducteur supplémentaire nommé « " + nom
                        + " » dans les options de la réservation " + r.getIdReservation()));
    }

    /** Nom du client lu dans utilisateur-service ; null s'il ne répond pas. */
    private Attendu attenduClient(Reservation r) {
        Map<String, Object> user;
        try {
            user = userClient.getUser(r.getClientId());
        } catch (ResourceNotFoundException e) {
            throw e;
        } catch (RuntimeException e) {
            user = null;
        }
        return new Attendu(nomClient(user), dateNaissanceClient(user), null);
    }

    static String nomClient(Map<String, Object> user) {
        if (user == null) {
            return null;
        }
        String complet = premier(user, "nomComplet", "fullName", "name");
        if (complet != null) {
            return complet;
        }
        String prenom = premier(user, "prenom", "firstName", "firstname");
        String nom = premier(user, "nom", "lastName", "lastname");
        if (prenom != null || nom != null) {
            return ((prenom == null ? "" : prenom) + " " + (nom == null ? "" : nom)).trim();
        }
        return null;
    }

    private static LocalDate dateNaissanceClient(Map<String, Object> user) {
        String d = user == null ? null : premier(user, "dateNaissance", "birthDate", "dateOfBirth");
        return date(d);
    }

    private static String premier(Map<String, Object> user, String... cles) {
        for (String cle : cles) {
            Object v = user.get(cle);
            if (v != null && !v.toString().isBlank()) {
                return v.toString().trim();
            }
        }
        return null;
    }

    // =====================================================================
    // Décision (static : testable sans base ni IA)
    // =====================================================================

    /** definitif : une règle n'est pas respectée ; sinon un refus vient d'une photo à refaire. */
    record Decision(StatutVerificationPermis statut, boolean definitif, List<String> motifs, PermisLu lu,
                    LocalDate dateNaissance, LocalDate dateDelivrance, LocalDate dateExpiration) {
        static Decision illisible(String motif) {
            return new Decision(StatutVerificationPermis.REFUSE, false, List.of(motif, AUTRE_PHOTO), null, null, null, null);
        }
    }

    /**
     * VALIDE seulement si toutes les règles ont pu être contrôlées et sont respectées. Une règle non respectée ou
     * une information illisible : REFUSE (dans le second cas, le client est invité à envoyer une autre photo).
     */
    static Decision decider(PermisLu lu, Attendu attendu, LocalDate debut, LocalDate fin, int ageMinimum) {
        if (lu == null || !lu.lisible()) {
            return Decision.illisible("Photo illisible ou document qui n'est pas un permis de conduire");
        }
        List<String> refus = new ArrayList<>();
        List<String> manquants = new ArrayList<>();
        LocalDate naissance = date(lu.dateNaissance());
        LocalDate delivrance = date(lu.dateDelivrance());
        LocalDate expiration = date(lu.dateExpiration());

        // 1. Nom
        if (vide(lu.nomComplet()) == null) {
            manquants.add("Nom illisible sur le permis");
        } else if (attendu.nomComplet() == null) {
            manquants.add("Nom du client inconnu : comparaison impossible");
        } else if (!memeNom(attendu.nomComplet(), lu.nomComplet())) {
            refus.add("Le nom sur le permis (« " + lu.nomComplet() + " ») ne correspond pas à « "
                    + attendu.nomComplet() + " »");
        }

        // 2. Date de naissance et âge minimum
        if (naissance == null) {
            manquants.add("Date de naissance illisible : âge non vérifié");
        } else {
            if (attendu.dateNaissance() != null && !attendu.dateNaissance().equals(naissance)) {
                refus.add("Date de naissance du permis (" + naissance + ") différente de celle déclarée ("
                        + attendu.dateNaissance() + ")");
            }
            int age = Period.between(naissance, debut).getYears();
            if (age < ageMinimum) {
                refus.add("Le conducteur aura " + age + " ans le " + debut + " : minimum " + ageMinimum + " ans");
            }
        }

        // 3. Numéro de permis (s'il a été déclaré avec le conducteur supplémentaire)
        if (attendu.numeroPermis() != null && !attendu.numeroPermis().isBlank()) {
            if (vide(lu.numeroPermis()) == null) {
                manquants.add("Numéro de permis illisible");
            } else if (!alphanumerique(attendu.numeroPermis()).equals(alphanumerique(lu.numeroPermis()))) {
                refus.add("Numéro de permis (" + lu.numeroPermis() + ") différent de celui déclaré ("
                        + attendu.numeroPermis() + ")");
            }
        }

        // 4. Validité sur toute la période de location
        if (delivrance != null && delivrance.isAfter(debut)) {
            refus.add("Permis délivré le " + delivrance + ", après le début de la location (" + debut + ")");
        }
        if (expiration == null) {
            manquants.add("Date d'expiration illisible : validité non vérifiée");
        } else if (expiration.isBefore(fin)) {
            refus.add("Le permis expire le " + expiration + ", avant la fin de la location (" + fin + ")");
        }

        if (vide(lu.remarque()) != null) {
            manquants.add("Remarque de l'IA : " + lu.remarque());
        }

        StatutVerificationPermis statut;
        List<String> motifs = new ArrayList<>(refus);
        if (!refus.isEmpty()) {
            statut = StatutVerificationPermis.REFUSE;
            motifs.addAll(manquants);
        } else if (manquants.stream().anyMatch(m -> !m.startsWith("Remarque de l'IA"))) {
            statut = StatutVerificationPermis.REFUSE;
            motifs.addAll(manquants);
            motifs.add(AUTRE_PHOTO);
        } else {
            statut = StatutVerificationPermis.VALIDE;
            motifs.addAll(manquants); // une simple remarque n'empêche pas la validation
        }
        return new Decision(statut, !refus.isEmpty(), motifs, lu, naissance, delivrance, expiration);
    }

    /**
     * Même personne si tous les mots d'un nom se retrouvent dans l'autre, sans tenir compte des accents,
     * de la casse, de l'ordre ni des tirets (« Ben Ali Mohamed » = « Mohamed BEN-ALI »).
     * Un deuxième prénom présent d'un seul côté est toléré.
     */
    static boolean memeNom(String a, String b) {
        Set<String> motsA = mots(a);
        Set<String> motsB = mots(b);
        if (motsA.isEmpty() || motsB.isEmpty()) {
            return false;
        }
        return motsA.containsAll(motsB) || motsB.containsAll(motsA);
    }

    private static Set<String> mots(String nom) {
        if (nom == null) {
            return Set.of();
        }
        String sansAccents = Normalizer.normalize(nom, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        Set<String> mots = new HashSet<>();
        for (String mot : sansAccents.toUpperCase(Locale.ROOT).split("[^A-Z]+")) {
            if (!mot.isEmpty()) {
                mots.add(mot);
            }
        }
        return mots;
    }

    private static String alphanumerique(String s) {
        return s.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    static LocalDate date(String iso) {
        if (iso == null || iso.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(iso.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String vide(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String tronquer(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private void verifierImage(byte[] image, String mediaType) {
        if (image == null || image.length == 0) {
            throw new BadRequestException("image obligatoire (photo du permis)");
        }
        if (mediaType == null || !FORMATS_ACCEPTES.contains(mediaType.toLowerCase())) {
            throw new BadRequestException("Format d'image non pris en charge : " + mediaType
                    + " (JPEG, PNG, WEBP ou GIF)");
        }
        if (image.length > iaProps.tailleMaxImageKo() * 1024L) {
            throw new BadRequestException("Image trop lourde : " + image.length / 1024 + " Ko (maximum "
                    + iaProps.tailleMaxImageKo() + " Ko)");
        }
    }
}
