package com.driveaway.reservation.service;

import com.driveaway.reservation.client.UserClient;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.dto.objet.FicheObjetResponse;
import com.driveaway.reservation.dto.objet.ObjetPerduRequest;
import com.driveaway.reservation.dto.objet.ObjetPerduResponse;
import com.driveaway.reservation.dto.objet.ObjetTrouveRequest;
import com.driveaway.reservation.dto.objet.ObjetTrouveResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.exception.ServiceIndisponibleException;
import com.driveaway.reservation.ia.AnalyseImpossibleException;
import com.driveaway.reservation.ia.LecteurObjet;
import com.driveaway.reservation.messaging.ObjetEvenement;
import com.driveaway.reservation.messaging.ReservationProducer;
import com.driveaway.reservation.model.CategorieObjet;
import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.ObjetPerdu;
import com.driveaway.reservation.model.ObjetTrouve;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.ObjetPerduRepository;
import com.driveaway.reservation.repository.ObjetTrouveRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Objets oubliés dans les voitures.
 * <ol>
 *   <li>Le client décrit son objet, l'agence note ceux qu'elle trouve. Le type vient des mots simples, sinon de
 *       l'IA gratuite (« mes ray-ban »), et la personne le vérifie.</li>
 *   <li>À chaque ajout, {@link ComparaisonObjets} compare les deux listes ; le client concerné est prévenu.</li>
 *   <li>Le client passe à l'agence : l'agent remet l'objet, ou écarte la proposition si ce n'est pas le bon.</li>
 * </ol>
 */
@Service
@Transactional
public class ObjetService {

    private static final Logger log = LoggerFactory.getLogger(ObjetService.class);

    private final LecteurObjet lecteur;
    private final ObjetPerduRepository perduRepository;
    private final ObjetTrouveRepository trouveRepository;
    private final ContratRepository contratRepository;
    private final VehiculeClient vehiculeClient;
    private final UserClient userClient;
    private final ReservationProducer reservationProducer;

    public ObjetService(LecteurObjet lecteur, ObjetPerduRepository perduRepository,
                        ObjetTrouveRepository trouveRepository, ContratRepository contratRepository,
                        VehiculeClient vehiculeClient, UserClient userClient,
                        ReservationProducer reservationProducer) {
        this.lecteur = lecteur;
        this.perduRepository = perduRepository;
        this.trouveRepository = trouveRepository;
        this.contratRepository = contratRepository;
        this.vehiculeClient = vehiculeClient;
        this.userClient = userClient;
        this.reservationProducer = reservationProducer;
    }

    /** Propose le type et la couleur sans rien enregistrer. IA arrêtée : le type est à choisir soi-même. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public FicheObjetResponse analyser(String description) {
        CategorieObjet categorie = ComparaisonObjets.categorie(description);
        if (categorie == null) {
            try {
                categorie = lecteur.categorie(description);
            } catch (AnalyseImpossibleException e) {
                log.warn("Objet non classé par l'IA : {}", e.getMessage());
            }
        }
        return new FicheObjetResponse(categorie, ComparaisonObjets.couleur(description));
    }

    /** Le client déclare un objet oublié dans la voiture de sa réservation. */
    public ObjetPerduResponse declarer(Long reservationId, ObjetPerduRequest req) {
        Contrat c = contratRepository.findByReservationIdReservation(reservationId)
                .orElseThrow(() -> new ResourceNotFoundException("Pas de contrat pour la réservation " + reservationId));
        if (c.getKilometrageDepart() == null) {
            throw new ConflictException("Vous n'avez pas encore eu la voiture");
        }
        String description = req.description().trim();
        if (perduRepository.findByContratReservationIdReservationOrderByIdObjetPerduDesc(reservationId).stream()
                .anyMatch(p -> p.getObjetRendu() == null && p.getDescription().equalsIgnoreCase(description))) {
            throw new ConflictException("Vous avez déjà déclaré cet objet");
        }
        ObjetPerdu p = new ObjetPerdu();
        p.setContrat(c);
        p.setVehiculeId(c.getReservation().getVehiculeId());
        p.setDescription(description);
        p.setCategorie(req.categorie());
        p.setCouleur(req.couleur());
        p.setDateDeclaration(LocalDateTime.now());
        perduRepository.save(p);
        ObjetPerduResponse reponse = reponse(p);
        if (reponse.statut() == ObjetPerduResponse.Statut.PROPOSE) {
            prevenir(p);
        }
        return reponse;
    }

    @Transactional(readOnly = true)
    public List<ObjetPerduResponse> parReservation(Long reservationId) {
        return perduRepository.findByContratReservationIdReservationOrderByIdObjetPerduDesc(reservationId).stream()
                .map(this::reponse).toList();
    }

    /** Objets que les clients cherchent encore. */
    @Transactional(readOnly = true)
    public List<ObjetPerduResponse> recherches() {
        return perduRepository.recherches().stream().map(this::reponse).toList();
    }

    /** L'agence note un objet trouvé ; les clients qui cherchent un objet ressemblant sont prévenus. */
    public ObjetTrouveResponse noter(ObjetTrouveRequest req) {
        if (req.dateTrouve().isBefore(LocalDate.now().minusYears(5))) {
            throw new BadRequestException("L'objet a été trouvé il y a plus de 5 ans : vérifiez l'année");
        }
        List<VehiculeDto> flotte = vehiculeClient.listerVehicules();
        if (flotte == null) {
            throw new ServiceIndisponibleException("vehicule-service est indisponible : voiture impossible à vérifier");
        }
        if (flotte.stream().noneMatch(v -> req.vehiculeId().equals(v.idVehicule()))) {
            throw new ResourceNotFoundException("Voiture introuvable : " + req.vehiculeId());
        }
        ObjetTrouve t = new ObjetTrouve();
        t.setVehiculeId(req.vehiculeId());
        t.setDescription(req.description().trim());
        t.setCategorie(req.categorie());
        t.setCouleur(req.couleur());
        t.setDateTrouve(req.dateTrouve());
        trouveRepository.save(t);
        List<ObjetPerdu> candidats = perduRepository.recherches().stream()
                .filter(p -> ComparaisonObjets.correspond(p, t)).toList();
        candidats.forEach(this::prevenir);
        log.info("Objet trouvé n° {} (véhicule {}) : {} correspondance(s)", t.getIdObjetTrouve(), t.getVehiculeId(),
                candidats.size());
        return reponse(t, candidats);
    }

    @Transactional(readOnly = true)
    public List<ObjetTrouveResponse> trouves() {
        List<ObjetPerdu> recherches = perduRepository.recherches();
        return trouveRepository.findAllByOrderByIdObjetTrouveDesc().stream().map(t -> reponse(t, recherches)).toList();
    }

    /** L'objet est remis au client ; les autres clients qui le réclamaient ne le voient plus. */
    public ObjetTrouveResponse remettre(Long trouveId, Long perduId) {
        ObjetTrouve t = trouver(trouveId);
        ObjetPerdu p = correspondance(t, perduId);
        t.setDateRemise(LocalDateTime.now());
        p.setObjetRendu(t);
        return reponse(t, List.of());
    }

    /** Ce n'est pas l'objet du client : la paire n'est plus proposée. */
    public ObjetTrouveResponse ecarter(Long trouveId, Long perduId) {
        ObjetTrouve t = trouver(trouveId);
        correspondance(t, perduId).getEcartes().add(trouveId);
        return reponse(t, perduRepository.recherches());
    }

    /** Erreur de saisie. */
    public void supprimer(Long trouveId) {
        ObjetTrouve t = trouver(trouveId);
        if (t.getDateRemise() != null) {
            throw new ConflictException("Cet objet a été rendu : il reste dans l'historique");
        }
        trouveRepository.delete(t);
    }

    // ---------- Helpers ----------

    private ObjetTrouve trouver(Long id) {
        return trouveRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Objet trouvé introuvable : " + id));
    }

    private ObjetPerdu correspondance(ObjetTrouve t, Long perduId) {
        if (t.getDateRemise() != null) {
            throw new ConflictException("Cet objet a déjà été rendu");
        }
        ObjetPerdu p = perduRepository.findById(perduId)
                .orElseThrow(() -> new ResourceNotFoundException("Déclaration introuvable : " + perduId));
        if (!ComparaisonObjets.correspond(p, t)) {
            throw new ConflictException("Cet objet ne correspond pas à la déclaration du client");
        }
        return p;
    }

    private ObjetPerduResponse reponse(ObjetPerdu p) {
        return ObjetPerduResponse.from(p, p.getObjetRendu() == null
                && trouveRepository.findByVehiculeIdAndDateRemiseIsNull(p.getVehiculeId()).stream()
                .anyMatch(t -> ComparaisonObjets.correspond(p, t)));
    }

    private static ObjetTrouveResponse reponse(ObjetTrouve t, List<ObjetPerdu> recherches) {
        return ObjetTrouveResponse.from(t, recherches.stream().filter(p -> ComparaisonObjets.correspond(p, t))
                .map(p -> ObjetPerduResponse.from(p, true)).toList());
    }

    private void prevenir(ObjetPerdu p) {
        Long perduId = p.getIdObjetPerdu();
        Long reservationId = p.getContrat().getReservation().getIdReservation();
        Long clientId = p.getContrat().getReservation().getClientId();
        String message = "Vous cherchez : « " + p.getDescription() + " ». Un objet qui lui ressemble a été trouvé dans "
                + "la voiture (réservation n° " + reservationId + "). Passez à l'agence pour le vérifier.";
        ApresCommit.executer(() -> reservationProducer.publierObjet(new ObjetEvenement(RabbitMQConfig.OBJET_RETROUVE,
                email(clientId), "Votre objet est peut-être retrouvé", message, "RESERVATION", "reservation-service",
                perduId, reservationId, clientId, LocalDateTime.now())));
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
}
