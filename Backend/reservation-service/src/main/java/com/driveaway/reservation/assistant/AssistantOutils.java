package com.driveaway.reservation.assistant;

import com.anthropic.models.beta.messages.BetaToolUseBlock;
import com.driveaway.reservation.client.AgenceClient;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.config.AssistantProperties;
import com.driveaway.reservation.dto.CalendrierPrixResponse;
import com.driveaway.reservation.dto.CalendrierPrixResponse.Offre;
import com.driveaway.reservation.dto.ReservationResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.exception.ConflictException;
import com.driveaway.reservation.exception.ResourceNotFoundException;
import com.driveaway.reservation.exception.ServiceIndisponibleException;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.service.CalendrierPrixService;
import com.driveaway.reservation.service.ReservationService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Exécute les outils demandés par Claude avec les services existants : mêmes règles, mêmes prix que l'API
 * classique. Les erreurs métier (dates invalides, véhicule déjà réservé...) sont renvoyées à Claude comme
 * résultat en erreur : il les explique au client ou essaie autre chose.
 */
@Component
public class AssistantOutils {

    private static final Logger log = LoggerFactory.getLogger(AssistantOutils.class);
    private static final Set<String> STATUTS_EXCLUS = Set.of("HORS_SERVICE");
    private static final int OFFRES_MAX = 8;

    /** Résultat d'un outil : contenu JSON (ou message d'erreur), et résumé lisible pour la réponse HTTP. */
    public record Resultat(String contenu, boolean erreur, String resume) {
    }

    private final VehiculeClient vehiculeClient;
    private final AgenceClient agenceClient;
    private final CalendrierPrixService calendrierPrixService;
    private final ReservationService reservationService;
    private final AssistantProperties props;
    private final ObjectMapper json;

    public AssistantOutils(VehiculeClient vehiculeClient, AgenceClient agenceClient,
                           CalendrierPrixService calendrierPrixService, ReservationService reservationService,
                           AssistantProperties props, ObjectMapper json) {
        this.vehiculeClient = vehiculeClient;
        this.agenceClient = agenceClient;
        this.calendrierPrixService = calendrierPrixService;
        this.reservationService = reservationService;
        this.props = props;
        this.json = json;
    }

    public Resultat executer(BetaToolUseBlock appel, Conversation conversation) {
        String nom = appel.name();
        try {
            return switch (nom) {
                case "rechercher_vehicules" -> rechercherVehicules(appel.input(Outils.RechercherVehicules.class), conversation);
                case "lister_agences" -> listerAgences(appel.input(Outils.ListerAgences.class));
                case "calendrier_prix" -> calendrierPrix(appel.input(Outils.CalendrierPrix.class), conversation);
                case "verifier_disponibilite" -> verifierDisponibilite(appel.input(Outils.VerifierDisponibilite.class));
                case "mes_reservations" -> mesReservations(appel.input(Outils.MesReservations.class), conversation);
                case "proposer_reservation" -> proposer(appel.input(Outils.ProposerReservation.class), conversation);
                default -> erreur(nom, "Outil inconnu : " + nom);
            };
        } catch (BadRequestException | ConflictException | ResourceNotFoundException | ServiceIndisponibleException e) {
            return erreur(nom, e.getMessage());
        } catch (DateTimeParseException e) {
            return erreur(nom, "Date invalide (format attendu AAAA-MM-JJ) : " + e.getParsedString());
        } catch (RuntimeException e) {
            log.warn("Outil {} en échec : {}", nom, e.toString());
            return erreur(nom, "Erreur technique pendant l'outil " + nom + " : réessayer ou proposer la réservation "
                    + "classique au client");
        }
    }

    // =====================================================================
    // Outils
    // =====================================================================

    private Resultat rechercherVehicules(Outils.RechercherVehicules in, Conversation conversation) {
        List<VehiculeDto> flotte = vehiculeClient.listerVehicules();
        if (flotte == null) {
            throw new ServiceIndisponibleException("vehicule-service indisponible : liste des véhicules inaccessible");
        }
        String categorie = vide(in.categorie);
        List<Map<String, Object>> vehicules = new ArrayList<>();
        for (VehiculeDto v : flotte) {
            if (v.idVehicule() == null || STATUTS_EXCLUS.contains(String.valueOf(v.statut()))) {
                continue;
            }
            if (categorie != null && !normaliser(categorie).equals(normaliser(v.nomCategorie()))) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("vehiculeId", v.idVehicule());
            m.put("marque", v.marque());
            m.put("modele", v.modele());
            m.put("categorie", v.nomCategorie());
            m.put("statutActuel", v.statut());
            m.put("prixJournalier", prixConnu(v, conversation));
            vehicules.add(m);
        }
        Map<String, Object> resultat = new LinkedHashMap<>();
        resultat.put("vehicules", vehicules);
        resultat.put("note", "statutActuel est l'état aujourd'hui ; la disponibilité sur des dates se vérifie avec "
                + "calendrier_prix ou verifier_disponibilite. Les véhicules sans prixJournalier ne sont pas réservables "
                + "par l'assistant.");
        return ok("Recherche des véhicules" + (categorie == null ? "" : " " + categorie) + " : " + vehicules.size(),
                resultat);
    }

    private Resultat listerAgences(Outils.ListerAgences in) {
        List<Map<String, Object>> agences = agenceClient.listerAgences();
        if (agences == null) {
            throw new ServiceIndisponibleException("agence-service indisponible : demander au client l'identifiant "
                    + "de l'agence");
        }
        String ville = vide(in.ville);
        List<Map<String, Object>> resultat = agences.stream()
                .filter(a -> ville == null || a.values().stream()
                        .anyMatch(v -> v != null && normaliser(v.toString()).contains(normaliser(ville))))
                .map(AssistantOutils::resumeAgence)
                .toList();
        return ok("Agences" + (ville == null ? "" : " à " + ville) + " : " + resultat.size(), Map.of("agences", resultat));
    }

    private Resultat calendrierPrix(Outils.CalendrierPrix in, Conversation conversation) {
        exiger(in.vehiculeId, "vehiculeId");
        exiger(in.dureeJours, "dureeJours");
        exiger(in.agenceRetraitId, "agenceRetraitId");
        BigDecimal prix = prixJournalier(vehicule(in.vehiculeId), conversation);
        CalendrierPrixResponse cal = calendrierPrixService.calendrier(in.vehiculeId, date(in.debutFenetre),
                date(in.finFenetre), in.dureeJours, prix, in.agenceRetraitId, retour(in.agenceRetourId));
        List<Offre> moinsCheres = cal.offres().stream().filter(Offre::disponible)
                .sorted(Comparator.comparing(Offre::montantTotal)).limit(OFFRES_MAX).toList();
        Map<String, Object> resultat = new LinkedHashMap<>();
        resultat.put("vehiculeId", cal.vehiculeId());
        resultat.put("dureeJours", cal.dureeJours());
        resultat.put("prixJournalier", cal.prixJournalier());
        resultat.put("nombreDatesDisponibles", cal.nombreDatesDisponibles());
        resultat.put("meilleureOffre", cal.meilleureOffre());
        resultat.put("offresLesMoinsCheres", moinsCheres);
        resultat.put("suggestionsDuree", cal.suggestionsDuree());
        return ok("Calendrier des prix du véhicule " + in.vehiculeId + " (" + in.dureeJours + " jours, "
                + cal.nombreDatesDisponibles() + " dates libres)", resultat);
    }

    private Resultat verifierDisponibilite(Outils.VerifierDisponibilite in) {
        exiger(in.vehiculeId, "vehiculeId");
        LocalDate debut = date(in.dateDebut);
        LocalDate fin = date(in.dateFin);
        boolean libre = reservationService.estDisponible(in.vehiculeId, debut, fin);
        return ok("Disponibilité du véhicule " + in.vehiculeId + " du " + debut + " au " + fin + " : "
                + (libre ? "libre" : "déjà réservé"), Map.of("vehiculeId", in.vehiculeId, "dateDebut", debut,
                "dateFin", fin, "disponible", libre));
    }

    private Resultat mesReservations(Outils.MesReservations in, Conversation conversation) {
        boolean toutes = Boolean.TRUE.equals(in.toutes);
        List<ReservationResponse> reservations = reservationService
                .rechercher(conversation.clientId(), null, null, null, null, PageRequest.of(0, 20))
                .stream()
                .filter(r -> toutes || r.statut() == StatutReservation.EN_ATTENTE
                        || r.statut() == StatutReservation.CONFIRMEE)
                .toList();
        return ok("Réservations du client : " + reservations.size(), Map.of("reservations", reservations));
    }

    /** Calcule le prix exact (mêmes règles que la création) et garde la proposition jusqu'à la confirmation. */
    private Resultat proposer(Outils.ProposerReservation in, Conversation conversation) {
        exiger(in.vehiculeId, "vehiculeId");
        exiger(in.agenceRetraitId, "agenceRetraitId");
        LocalDate debut = date(in.dateDebut);
        LocalDate fin = date(in.dateFin);
        if (fin.isBefore(debut)) {
            throw new BadRequestException("dateFin doit être supérieure ou égale à dateDebut");
        }
        VehiculeDto v = vehicule(in.vehiculeId);
        BigDecimal prix = prixJournalier(v, conversation);
        int duree = (int) ChronoUnit.DAYS.between(debut, fin) + 1;
        Long agenceRetour = retour(in.agenceRetourId);
        CalendrierPrixResponse cal = calendrierPrixService.calendrier(in.vehiculeId, debut, fin, duree, prix,
                in.agenceRetraitId, agenceRetour);
        Offre offre = cal.offres().stream().filter(o -> o.dateDebut().equals(debut)).findFirst()
                .orElseThrow(() -> new BadRequestException("dateDebut (" + debut + ") est déjà passée"));
        if (!offre.disponible()) {
            throw new ConflictException("Véhicule " + in.vehiculeId + " indisponible du " + debut + " au " + fin
                    + " (" + offre.motifIndisponibilite() + ")");
        }
        Proposition p = new Proposition(in.vehiculeId, v.marque(), v.modele(), v.nomCategorie(), debut, fin, duree,
                in.agenceRetraitId, agenceRetour != null ? agenceRetour : in.agenceRetraitId, prix,
                offre.montantLocation(), offre.fraisAllerSimple(), offre.montantTotal());
        conversation.proposer(p);
        Map<String, Object> resultat = new LinkedHashMap<>();
        resultat.put("proposition", p);
        resultat.put("important", "La réservation n'est PAS encore créée : le client doit cliquer sur « Confirmer ».");
        return ok("Proposition : véhicule " + in.vehiculeId + " du " + debut + " au " + fin + " pour "
                + offre.montantTotal() + " DT", resultat);
    }

    // =====================================================================
    // Outils internes
    // =====================================================================

    private VehiculeDto vehicule(Long id) {
        VehiculeDto v = vehiculeClient.getVehicule(id);
        if (v == null) {
            throw new ServiceIndisponibleException("vehicule-service indisponible : véhicule " + id + " inaccessible");
        }
        return v;
    }

    /** Le tarif du catalogue d'abord, sinon le prix de la catégorie (null si aucun). */
    private BigDecimal prixConnu(VehiculeDto v, Conversation conversation) {
        if (conversation.sansTarif(v.idVehicule())) {
            return null;
        }
        BigDecimal prix = conversation.tarif(v.idVehicule());
        return prix != null ? prix : props.prixPour(v.nomCategorie());
    }

    private BigDecimal prixJournalier(VehiculeDto v, Conversation conversation) {
        BigDecimal prix = prixConnu(v, conversation);
        if (prix == null) {
            throw new BadRequestException("Pas de prix pour le véhicule " + v.idVehicule() + " (catégorie « "
                    + v.nomCategorie() + " »)" + " : choisir un autre véhicule");
        }
        return prix;
    }

    private static Map<String, Object> resumeAgence(Map<String, Object> a) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (String cle : List.of("idAgence", "id", "nom", "nomAgence", "ville", "adresse")) {
            if (a.get(cle) != null) {
                m.put(cle, a.get(cle));
            }
        }
        return m.isEmpty() ? a : m;
    }

    private Resultat ok(String resume, Object contenu) {
        try {
            return new Resultat(json.writeValueAsString(contenu), false, resume);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Resultat erreur(String outil, String message) {
        return new Resultat(message, true, outil + " : " + message);
    }

    private static Long retour(Long agenceRetourId) {
        return agenceRetourId == null || agenceRetourId <= 0 ? null : agenceRetourId;
    }

    private static void exiger(Object valeur, String nom) {
        if (valeur == null) {
            throw new BadRequestException(nom + " obligatoire");
        }
    }

    private static LocalDate date(String iso) {
        if (iso == null || iso.isBlank()) {
            throw new BadRequestException("Date obligatoire (format AAAA-MM-JJ)");
        }
        return LocalDate.parse(iso.trim());
    }

    private static String vide(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String normaliser(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).trim();
    }
}
