package com.driveaway.reservation.service;

import com.driveaway.reservation.client.UserClient;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.config.ListeAttenteProperties;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.config.SurclassementProperties;
import com.driveaway.reservation.dto.ReservationRequest;
import com.driveaway.reservation.dto.attente.PropositionResponse;
import com.driveaway.reservation.dto.attente.PropositionsRequest;
import com.driveaway.reservation.dto.attente.VehiculeSemblableResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.exception.ServiceIndisponibleException;
import com.driveaway.reservation.messaging.PropositionEvenement;
import com.driveaway.reservation.messaging.ReservationProducer;
import com.driveaway.reservation.model.DemandeAttente;
import com.driveaway.reservation.model.PropositionVehicule;
import com.driveaway.reservation.model.StatutDemandeAttente;
import com.driveaway.reservation.model.StatutProposition;
import com.driveaway.reservation.repository.DemandeAttenteRepository;
import com.driveaway.reservation.repository.PropositionVehiculeRepository;
import com.driveaway.reservation.repository.VerrouVehiculeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Voitures semblables proposées à un client de la liste d'attente.
 * <ul>
 *   <li>L'agent choisit 1 à 3 voitures libres aux mêmes dates (même catégorie, sinon supérieure).</li>
 *   <li>Elles sont bloquées pour ce client pendant la durée de l'offre (2 h par défaut).</li>
 *   <li>Il en accepte une : la réservation est créée au prix annoncé. Il refuse ou ne répond pas :
 *       il <b>garde sa place</b> dans la file de la voiture demandée.</li>
 * </ul>
 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)   // relit les données validées pendant l'attente d'un verrou
public class PropositionService {

    private static final Logger log = LoggerFactory.getLogger(PropositionService.class);
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter HEURE = DateTimeFormatter.ofPattern("HH:mm");

    private final PropositionVehiculeRepository propositionRepository;
    private final DemandeAttenteRepository demandeRepository;
    private final VerrouVehiculeRepository verrouVehiculeRepository;
    private final ReservationService reservationService;
    private final FlotteService flotteService;
    private final VehiculeClient vehiculeClient;
    private final UserClient userClient;
    private final ReservationProducer reservationProducer;
    private final ApplicationEventPublisher evenementsInternes;
    private final SurclassementProperties categories;
    private final ListeAttenteProperties props;
    private final TarifService tarifService;

    public PropositionService(PropositionVehiculeRepository propositionRepository,
                              DemandeAttenteRepository demandeRepository,
                              VerrouVehiculeRepository verrouVehiculeRepository,
                              ReservationService reservationService, FlotteService flotteService,
                              VehiculeClient vehiculeClient, UserClient userClient,
                              ReservationProducer reservationProducer, ApplicationEventPublisher evenementsInternes,
                              SurclassementProperties categories, ListeAttenteProperties props,
                              TarifService tarifService) {
        this.propositionRepository = propositionRepository;
        this.demandeRepository = demandeRepository;
        this.verrouVehiculeRepository = verrouVehiculeRepository;
        this.reservationService = reservationService;
        this.flotteService = flotteService;
        this.vehiculeClient = vehiculeClient;
        this.userClient = userClient;
        this.reservationProducer = reservationProducer;
        this.evenementsInternes = evenementsInternes;
        this.categories = categories;
        this.props = props;
        this.tarifService = tarifService;
    }

    // ---------- Côté agence ----------

    /** Voitures libres aux dates de la demande : même catégorie d'abord, puis catégories supérieures. */
    @Transactional(readOnly = true)
    public List<VehiculeSemblableResponse> semblables(Long demandeId) {
        DemandeAttente d = demandeRepository.findById(demandeId).orElseThrow(() -> introuvable(demandeId));
        verifierEnAttente(d);
        List<VehiculeDto> flotte = flotte();
        String categorie = demandee(d, flotte).nomCategorie();
        return semblables(d, flotte).stream()
                .map(v -> new VehiculeSemblableResponse(v.idVehicule(), v.marque(), v.modele(), v.immatriculation(),
                        v.nomCategorie(), categorie != null && categorie.equalsIgnoreCase(v.nomCategorie())))
                .toList();
    }

    /** Envoie 1 à 3 voitures au client, qui est prévenu et a un temps limité pour répondre. */
    public void proposer(Long demandeId, PropositionsRequest req) {
        // Appels aux autres services avant tout verrou en base
        List<VehiculeDto> flotte = flotte();
        // Tarif officiel, pas le prix envoyé : la Gateway laisse aussi les clients appeler cette adresse
        List<PropositionsRequest.Voiture> proposees = req.voitures().stream()
                .map(v -> new PropositionsRequest.Voiture(v.vehiculeId(),
                        tarifService.prixJournalier(v.vehiculeId(), v.prixJournalier())))
                .toList();
        DemandeAttente d = verrouiller(demandeId);
        verifierEnAttente(d);
        LocalDateTime maintenant = LocalDateTime.now();
        List<PropositionVehicule> ouvertes = propositionRepository
                .findByDemandeIdAndStatut(demandeId, StatutProposition.ENVOYEE);
        if (ouvertes.stream().anyMatch(p -> p.estActive(maintenant))) {
            throw new ConflictException("Des voitures sont déjà proposées à ce client : attendez sa réponse");
        }
        ouvertes.forEach(p -> p.setStatut(StatutProposition.EXPIREE));

        List<Long> choisies = proposees.stream().map(PropositionsRequest.Voiture::vehiculeId).sorted().toList();
        if (choisies.stream().distinct().count() != choisies.size()) {
            throw new BadRequestException("La même voiture est choisie deux fois");
        }
        choisies.forEach(verrouVehiculeRepository::verrouiller);   // toujours dans le même ordre : pas d'interblocage
        Map<Long, VehiculeDto> libres = semblables(d, flotte).stream()
                .collect(Collectors.toMap(VehiculeDto::idVehicule, Function.identity()));

        LocalDateTime expireA = maintenant.plusMinutes(props.dureeOffreMinutes());
        for (PropositionsRequest.Voiture v : proposees) {
            if (!libres.containsKey(v.vehiculeId())) {
                throw new ConflictException("La voiture " + v.vehiculeId()
                        + " n'est plus libre à ces dates ou n'est pas semblable : actualisez la liste");
            }
            PropositionVehicule p = new PropositionVehicule();
            p.setDemandeId(demandeId);
            p.setVehiculeId(v.vehiculeId());
            p.setPrixJournalier(v.prixJournalier());
            p.setStatut(StatutProposition.ENVOYEE);
            p.setDateEnvoi(maintenant);
            p.setExpireA(expireA);
            propositionRepository.save(p);
        }

        String voitures = proposees.stream().map(v -> {
            VehiculeDto dto = libres.get(v.vehiculeId());
            return dto.marque() + " " + dto.modele() + " (" + v.prixJournalier().stripTrailingZeros().toPlainString()
                    + " DT/jour)";
        }).collect(Collectors.joining(", "));
        String message = "La voiture demandée n'est pas libre du " + d.getDateDebut().format(JOUR) + " au "
                + d.getDateFin().format(JOUR) + ". Nous vous proposons : " + voitures + ". Répondez avant "
                + expireA.format(HEURE) + " dans Réservations, onglet Liste d'attente.";
        ApresCommit.executer(() -> reservationProducer.publierProposition(new PropositionEvenement(
                RabbitMQConfig.ATTENTE_PROPOSITION, email(d.getClientId()), "Des voitures semblables sont disponibles",
                message, "RESERVATION", "reservation-service", demandeId, d.getClientId(), choisies,
                d.getDateDebut(), d.getDateFin(), expireA, maintenant)));
        log.info("Demande {} : voitures {} proposées au client {} jusqu'à {}", demandeId, choisies, d.getClientId(),
                expireA);
    }

    // ---------- Côté client ----------

    /** Le client choisit une voiture : réservation créée, les autres voitures redeviennent libres. */
    public void accepter(Long demandeId, Long propositionId) {
        DemandeAttente d = verrouiller(demandeId);
        PropositionVehicule choix = propositionRepository.findById(propositionId)
                .filter(p -> p.getDemandeId().equals(demandeId))
                .orElseThrow(() -> new ResourceNotFoundException("Proposition introuvable : " + propositionId));
        if (!choix.estActive(LocalDateTime.now())) {
            throw new ConflictException(choix.getStatut() == StatutProposition.ENVOYEE
                    || choix.getStatut() == StatutProposition.EXPIREE
                    ? "Cette proposition a expiré. Vous gardez votre place dans la liste d'attente"
                    : "Cette proposition n'est plus valable");
        }
        // La voiture demandée au départ s'était peut-être aussi libérée : elle passe au client suivant
        boolean avaitUneOffre = d.getStatut() == StatutDemandeAttente.OFFRE_ENVOYEE;
        choix.setStatut(StatutProposition.ACCEPTEE);
        d.setStatut(StatutDemandeAttente.ACCEPTEE);
        clore(demandeId, StatutProposition.RETIREE);
        demandeRepository.saveAndFlush(d);

        d.setReservationId(reservationService.creerAuPrixConvenu(new ReservationRequest(d.getClientId(), choix.getVehiculeId(),
                d.getAgenceRetraitId(), d.getAgenceRetourId(), d.getDateDebut(), d.getDateFin(),
                choix.getPrixJournalier())).idReservation());
        if (avaitUneOffre) {
            signalerVehiculeLibere(d.getVehiculeId());
        }
        log.info("Demande {} : voiture {} acceptée, réservation {} créée", demandeId, choix.getVehiculeId(),
                d.getReservationId());
    }

    /** Aucune voiture ne convient : le client garde sa place dans la file. */
    public void refuser(Long demandeId) {
        verrouiller(demandeId);
        if (clore(demandeId, StatutProposition.REFUSEE) == 0) {
            throw new ConflictException("Aucune proposition en cours pour cette demande");
        }
    }

    // ---------- Utilisé par la liste d'attente ----------

    /** Termine les propositions sans réponse d'une demande et libère leurs voitures. */
    int clore(Long demandeId, StatutProposition statut) {
        List<PropositionVehicule> ouvertes = propositionRepository
                .findByDemandeIdAndStatut(demandeId, StatutProposition.ENVOYEE);
        ouvertes.forEach(p -> {
            p.setStatut(statut);
            signalerVehiculeLibere(p.getVehiculeId());
        });
        return ouvertes.size();
    }

    int expirer(LocalDateTime maintenant) {
        List<PropositionVehicule> expirees = propositionRepository
                .findByStatutAndExpireABefore(StatutProposition.ENVOYEE, maintenant);
        expirees.forEach(p -> p.setStatut(StatutProposition.EXPIREE));
        return expirees.size();
    }

    @Transactional(readOnly = true)
    public List<PropositionResponse> lister(DemandeAttente d) {
        List<PropositionVehicule> propositions = propositionRepository
                .findByDemandeIdOrderByIdProposition(d.getIdDemande());
        if (propositions.isEmpty()) {
            return List.of();
        }
        BigDecimal demande = montant(d, d.getPrixJournalier());
        LocalDateTime maintenant = LocalDateTime.now();
        return propositions.stream().map(p -> {
            BigDecimal montant = montant(d, p.getPrixJournalier());
            // Délai dépassé mais traitement planifié pas encore passé : déjà expirée pour le lecteur
            StatutProposition statut = p.getStatut() == StatutProposition.ENVOYEE && !p.estActive(maintenant)
                    ? StatutProposition.EXPIREE : p.getStatut();
            return new PropositionResponse(p.getIdProposition(), p.getVehiculeId(), p.getPrixJournalier(), montant,
                    montant.subtract(demande), statut, p.getDateEnvoi(), p.getExpireA());
        }).toList();
    }

    // ---------- Helpers ----------

    private BigDecimal montant(DemandeAttente d, BigDecimal prixJournalier) {
        BigDecimal location = ReservationService.calculerMontant(d.getDateDebut(), d.getDateFin(), prixJournalier);
        return location.add(flotteService.tarifAllerSimple(d.getAgenceRetraitId(), d.getAgenceRetourId(),
                d.getDateFin(), location, null).fraisAllerSimple());
    }

    private List<VehiculeDto> semblables(DemandeAttente d, List<VehiculeDto> flotte) {
        boolean departImminent = !d.getDateDebut().isAfter(LocalDate.now().plusDays(1));
        return SurclassementService.remplacants(demandee(d, flotte), flotte, categories,
                v -> reservationService.estDisponible(v.idVehicule(), d.getDateDebut(), d.getDateFin()),
                departImminent);
    }

    private VehiculeDto demandee(DemandeAttente d, List<VehiculeDto> flotte) {
        return flotte.stream().filter(v -> d.getVehiculeId().equals(v.idVehicule())).findFirst()
                .orElseThrow(() -> new ConflictException(
                        "Le véhicule " + d.getVehiculeId() + " est inconnu de vehicule-service"));
    }

    private List<VehiculeDto> flotte() {
        List<VehiculeDto> flotte = vehiculeClient.listerVehicules();
        if (flotte == null) {
            throw new ServiceIndisponibleException(
                    "vehicule-service est indisponible : impossible de chercher des voitures semblables");
        }
        return flotte;
    }

    private void verifierEnAttente(DemandeAttente d) {
        if (d.getStatut() != StatutDemandeAttente.EN_ATTENTE) {
            throw new ConflictException("La demande " + d.getIdDemande() + " n'est plus en attente (statut : "
                    + d.getStatut() + ")");
        }
        if (d.getDateDebut().isBefore(LocalDate.now())) {
            throw new ConflictException("La date de départ de cette demande est déjà passée");
        }
    }

    /** Email du client pour la notification ; absent si utilisateur-service ne répond pas. */
    private String email(Long clientId) {
        try {
            Map<String, Object> client = userClient.getUser(clientId);
            return client != null && client.get("email") instanceof String email && !email.isBlank() ? email : null;
        } catch (RuntimeException e) {
            log.warn("Email du client {} introuvable : {}", clientId, e.toString());
            return null;
        }
    }

    private void signalerVehiculeLibere(Long vehiculeId) {
        ApresCommit.executer(() -> evenementsInternes.publishEvent(new VehiculeLibereEvent(vehiculeId)));
    }

    private DemandeAttente verrouiller(Long id) {
        return demandeRepository.verrouiller(id).orElseThrow(() -> introuvable(id));
    }

    private static ResourceNotFoundException introuvable(Long id) {
        return new ResourceNotFoundException("Demande de liste d'attente introuvable : " + id);
    }
}
