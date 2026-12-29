package com.driveaway.reservation.service;

import com.driveaway.reservation.client.UserClient;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.config.AmendeProperties;
import com.driveaway.reservation.config.IaProperties;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.dto.amende.AmendeRequest;
import com.driveaway.reservation.dto.amende.AmendeResponse;
import com.driveaway.reservation.dto.amende.LectureAmendeResponse;
import com.driveaway.reservation.dto.amende.ResponsablesResponse;
import com.driveaway.reservation.dto.amende.ResponsablesResponse.Location;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.exception.ServiceIndisponibleException;
import com.driveaway.reservation.ia.AmendeLue;
import com.driveaway.reservation.ia.AnalyseImpossibleException;
import com.driveaway.reservation.ia.LecteurAmende;
import com.driveaway.reservation.ia.NettetePhoto;
import com.driveaway.reservation.messaging.AmendeEvenement;
import com.driveaway.reservation.messaging.ReservationProducer;
import com.driveaway.reservation.model.Amende;
import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.StatutAmende;
import com.driveaway.reservation.repository.AmendeRepository;
import com.driveaway.reservation.repository.ContratRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Amendes reçues par l'agence, propriétaire des voitures.
 * <ol>
 *   <li>L'agent envoie la photo du PV : l'IA gratuite lit le numéro, la plaque, la date et le montant.</li>
 *   <li>L'agent vérifie la fiche. Ce service cherche la voiture, puis qui l'avait ce jour-là, d'après les dates
 *       <b>réelles</b> de départ et de retour des contrats (pas les dates prévues).</li>
 *   <li>Un client : il doit l'amende et les frais de dossier. Aucun : à la charge de l'agence. Deux (retour et
 *       départ le même jour, le contrat ne garde pas l'heure) : l'agent choisit.</li>
 * </ol>
 * La photo n'est pas conservée.
 */
@Service
@Transactional
public class AmendeService {

    private static final Logger log = LoggerFactory.getLogger(AmendeService.class);
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Set<String> FORMATS = Set.of("image/jpeg", "image/jpg", "image/png", "image/webp");

    private final LecteurAmende lecteur;
    private final AmendeRepository amendeRepository;
    private final ContratRepository contratRepository;
    private final VehiculeClient vehiculeClient;
    private final UserClient userClient;
    private final ReservationProducer reservationProducer;
    private final AmendeProperties props;
    private final IaProperties iaProps;

    public AmendeService(LecteurAmende lecteur, AmendeRepository amendeRepository, ContratRepository contratRepository,
                         VehiculeClient vehiculeClient, UserClient userClient, ReservationProducer reservationProducer,
                         AmendeProperties props, IaProperties iaProps) {
        this.lecteur = lecteur;
        this.amendeRepository = amendeRepository;
        this.contratRepository = contratRepository;
        this.vehiculeClient = vehiculeClient;
        this.userClient = userClient;
        this.reservationProducer = reservationProducer;
        this.props = props;
        this.iaProps = iaProps;
    }

    /** Lit la photo sans rien enregistrer. En cas de problème, l'agent remplit la fiche lui-même. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public LectureAmendeResponse lire(byte[] image, String mediaType) {
        verifierImage(image, mediaType);
        if (NettetePhoto.estFloue(image)) {
            return LectureAmendeResponse.vide("Photo trop floue : reprenez-la, ou remplissez la fiche à la main");
        }
        AmendeLue lue;
        try {
            lue = lecteur.lire(image);
        } catch (AnalyseImpossibleException e) {
            log.warn("PV non lu par l'IA : {}", e.getMessage());
            return LectureAmendeResponse.vide("L'IA ne répond pas : remplissez la fiche à la main");
        }
        if (!lue.estUnPv()) {
            return LectureAmendeResponse.vide("Cette photo n'est pas un PV lisible");
        }
        return new LectureAmendeResponse(tronquer(lue.numeroPv(), 50), tronquer(lue.immatriculation(), 30),
                lue.dateInfraction().isEmpty() ? null : LocalDate.parse(lue.dateInfraction()),
                montant(lue.montant()), tronquer(lue.motif(), 200), null);
    }

    @Transactional(readOnly = true)
    public ResponsablesResponse chercher(String immatriculation, LocalDate date) {
        verifierDate(date);
        VehiculeDto v = vehicule(immatriculation);
        return new ResponsablesResponse(v.idVehicule(), v.marque() + " " + v.modele(), frais(),
                contratRepository.locationsLe(v.idVehicule(), date).stream()
                        .map(c -> new Location(c.getIdContrat(), c.getNumeroContrat(),
                                c.getReservation().getIdReservation(), c.getReservation().getClientId(),
                                c.getDateDebutEffective(), c.getDateRetourEffective()))
                        .toList());
    }

    public AmendeResponse enregistrer(AmendeRequest req) {
        verifierDate(req.dateInfraction());
        String cle = cle(req.numeroPv());
        if (cle.isEmpty()) {
            throw new BadRequestException("Numéro du PV invalide");
        }
        amendeRepository.findByClePv(cle).ifPresent(a -> {
            throw new ConflictException("PV déjà traité : n° " + a.getNumeroPv() + " (le "
                    + a.getDateEnregistrement().format(JOUR) + ")");
        });
        VehiculeDto v = vehicule(req.immatriculation());
        Contrat contrat = responsable(contratRepository.locationsLe(v.idVehicule(), req.dateInfraction()),
                req.contratId());

        Amende a = new Amende();
        a.setNumeroPv(req.numeroPv().trim());
        a.setClePv(cle);
        a.setContrat(contrat);
        a.setVehiculeId(v.idVehicule());
        a.setImmatriculation(v.immatriculation());
        a.setDateInfraction(req.dateInfraction());
        a.setMotif(req.motif() == null || req.motif().isBlank() ? null : req.motif().trim());
        a.setMontant(req.montant().setScale(2, RoundingMode.HALF_UP));
        a.setFraisDossier(contrat == null ? BigDecimal.ZERO.setScale(2) : frais());
        a.setStatut(contrat == null ? StatutAmende.CHARGE_AGENCE : StatutAmende.A_PAYER);
        a.setDateEnregistrement(LocalDateTime.now());
        amendeRepository.save(a);

        AmendeResponse reponse = AmendeResponse.from(a);
        if (contrat != null) {
            String voiture = v.marque() + " " + v.modele();
            ApresCommit.executer(() -> reservationProducer.publierAmende(evenement(reponse, voiture)));
        }
        log.info("PV {} : véhicule {}, {}", a.getNumeroPv(), v.idVehicule(), contrat == null
                ? "à la charge de l'agence" : "réservation " + reponse.reservationId());
        return reponse;
    }

    @Transactional(readOnly = true)
    public List<AmendeResponse> lister() {
        return amendeRepository.lister().stream().map(AmendeResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<AmendeResponse> parReservation(Long reservationId) {
        return amendeRepository.findByContratReservationIdReservationOrderByIdAmendeDesc(reservationId).stream()
                .map(AmendeResponse::from).toList();
    }

    /** Le client a réglé l'amende à l'agence. */
    public AmendeResponse payer(Long id) {
        Amende a = trouver(id);
        if (a.getStatut() != StatutAmende.A_PAYER) {
            throw new ConflictException(a.getStatut() == StatutAmende.PAYEE ? "Cette amende est déjà payée"
                    : "Cette amende est à la charge de l'agence");
        }
        a.setStatut(StatutAmende.PAYEE);
        a.setDatePaiement(LocalDateTime.now());
        return AmendeResponse.from(a);
    }

    /** Erreur de saisie : l'amende est retirée et le PV peut être enregistré de nouveau. */
    public void supprimer(Long id) {
        Amende a = trouver(id);
        if (a.getStatut() == StatutAmende.PAYEE) {
            throw new ConflictException("Une amende payée ne peut pas être supprimée");
        }
        amendeRepository.delete(a);
    }

    // ---------- Règles (static : testables sans base ni IA) ----------

    /** Contrat responsable, ou null si personne n'avait loué la voiture. Jamais de choix au hasard. */
    static Contrat responsable(List<Contrat> locations, Long contratChoisi) {
        if (contratChoisi != null) {
            return locations.stream().filter(c -> contratChoisi.equals(c.getIdContrat())).findFirst()
                    .orElseThrow(() -> new BadRequestException("Ce contrat ne couvre pas le jour de l'infraction"));
        }
        if (locations.size() > 1) {
            throw new ConflictException("Plusieurs clients ont eu la voiture ce jour-là : choisissez le responsable");
        }
        return locations.isEmpty() ? null : locations.get(0);
    }

    /** « 60,000 DT », « 60.000 » (60 dinars et 0 millime) ou « 1 250,500 » : le dernier séparateur est la virgule. */
    static BigDecimal montant(String imprime) {
        String s = imprime.replaceAll("[^0-9.,]", "").replaceAll("^[.,]+|[.,]+$", "");
        if (s.isEmpty() || s.length() > 15) {
            return null;
        }
        int separateur = Math.max(s.lastIndexOf('.'), s.lastIndexOf(','));
        String nombre = separateur < 0 ? s
                : s.substring(0, separateur).replaceAll("[.,]", "") + "." + s.substring(separateur + 1);
        BigDecimal m = new BigDecimal(nombre).setScale(2, RoundingMode.HALF_UP);
        return m.signum() > 0 ? m : null;
    }

    /** « PV-2026 004512 » et « pv2026004512 » sont le même numéro ; même règle pour les plaques. */
    static String cle(String s) {
        return s == null ? "" : s.toUpperCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    // ---------- Helpers ----------

    private VehiculeDto vehicule(String immatriculation) {
        String plaque = cle(immatriculation);
        if (plaque.isEmpty()) {
            throw new BadRequestException("Plaque obligatoire");
        }
        List<VehiculeDto> flotte = vehiculeClient.listerVehicules();
        if (flotte == null) {
            throw new ServiceIndisponibleException("vehicule-service est indisponible : plaque impossible à vérifier");
        }
        return flotte.stream().filter(v -> plaque.equals(cle(v.immatriculation()))).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Aucune voiture de l'agence n'a la plaque "
                        + immatriculation.trim() + " : vérifiez le PV"));
    }

    private static void verifierDate(LocalDate date) {
        if (date.isAfter(LocalDate.now())) {
            throw new BadRequestException("La date de l'infraction n'est pas encore passée : vérifiez le PV");
        }
        if (date.isBefore(LocalDate.now().minusYears(5))) {
            throw new BadRequestException("L'infraction date de plus de 5 ans : vérifiez l'année");
        }
    }

    private BigDecimal frais() {
        return props.fraisDossier().setScale(2, RoundingMode.HALF_UP);
    }

    private Amende trouver(Long id) {
        return amendeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Amende introuvable : " + id));
    }

    private AmendeEvenement evenement(AmendeResponse a, String voiture) {
        String message = "Le " + a.dateInfraction().format(JOUR) + ", avec la " + voiture
                + (a.motif() == null ? "" : " (" + a.motif() + ")") + " : amende de " + dt(a.montant()) + " + "
                + dt(a.fraisDossier()) + " de frais de dossier = " + dt(a.total())
                + ". Détails dans Mes réservations, n° " + a.reservationId() + ".";
        return new AmendeEvenement(RabbitMQConfig.AMENDE_RECUE, email(a.clientId()),
                "Amende reçue pendant votre location", message, "RESERVATION", "reservation-service", a.idAmende(),
                a.reservationId(), a.clientId(), a.dateInfraction(), a.total(), a.dateEnregistrement());
    }

    private static String dt(BigDecimal montant) {
        return montant.stripTrailingZeros().toPlainString() + " DT";
    }

    private String email(Long clientId) {
        try {
            Map<String, Object> client = userClient.getUser(clientId);
            return client != null && client.get("email") instanceof String email && !email.isBlank() ? email : null;
        } catch (RuntimeException e) {
            log.warn("Email du client {} introuvable : {}", clientId, e.toString());
            return null;
        }
    }

    private void verifierImage(byte[] image, String mediaType) {
        if (image == null || image.length == 0) {
            throw new BadRequestException("Photo vide");
        }
        if (mediaType == null || !FORMATS.contains(mediaType.toLowerCase(Locale.ROOT))) {
            throw new BadRequestException("Format d'image non pris en charge : " + mediaType + " (JPEG, PNG ou WEBP)");
        }
        if (image.length > iaProps.tailleMaxImageKo() * 1024L) {
            throw new BadRequestException("Photo trop lourde (maximum " + iaProps.tailleMaxImageKo() + " Ko)");
        }
    }

    private static String tronquer(String s, int max) {
        return s.isBlank() ? null : s.length() <= max ? s : s.substring(0, max);
    }
}
