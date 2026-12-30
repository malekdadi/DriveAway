package com.driveaway.reservation.service;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.dto.CalendrierPrixResponse;
import com.driveaway.reservation.dto.CalendrierPrixResponse.NiveauDemande;
import com.driveaway.reservation.dto.CalendrierPrixResponse.Offre;
import com.driveaway.reservation.dto.CalendrierPrixResponse.RemiseDuree;
import com.driveaway.reservation.dto.CalendrierPrixResponse.SuggestionDuree;
import com.driveaway.reservation.dto.flotte.TarifAllerSimpleResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.DemandeAttenteRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Calendrier des prix "dates flexibles", comme sur les sites de vols : le client donne une durée et une
 * fenêtre de dates, le service teste chaque date de départ possible et renvoie prix, disponibilité,
 * niveau de demande, la meilleure offre et des suggestions de durée plus avantageuses.
 * <p>
 * Les prix sont calculés exactement comme à la création d'une réservation (remise longue durée +
 * frais d'aller simple selon l'agence de retour) : le prix affiché est le prix qui sera facturé.
 */
@Service
@Transactional(readOnly = true)
public class CalendrierPrixService {

    static final int DUREE_MAX_JOURS = 30;
    static final int FENETRE_MAX_JOURS = 90;

    /** Durées à partir desquelles une remise longue durée s'applique (voir ReservationService.tauxRemisePourcent). */
    static final List<Integer> PALIERS_REMISE = List.of(7, 14);

    static final String MOTIF_DEJA_RESERVE = "DEJA_RESERVE";
    static final String MOTIF_VEHICULE_INDISPONIBLE = "VEHICULE_INDISPONIBLE";

    /** Réservations qui bloquent le véhicule (les mêmes que pour la création d'une réservation). */
    private static final Set<StatutReservation> STATUTS_BLOQUANTS =
            EnumSet.of(StatutReservation.EN_ATTENTE, StatutReservation.CONFIRMEE);

    private final FlotteService flotteService;
    private final DemandeAttenteRepository demandeAttenteRepository;
    private final VehiculeClient vehiculeClient;

    public CalendrierPrixService(FlotteService flotteService, DemandeAttenteRepository demandeAttenteRepository) {
        this(flotteService, demandeAttenteRepository, null);
    }

    @Autowired
    public CalendrierPrixService(FlotteService flotteService,
                                 DemandeAttenteRepository demandeAttenteRepository,
                                 VehiculeClient vehiculeClient) {
        this.flotteService = flotteService;
        this.demandeAttenteRepository = demandeAttenteRepository;
        this.vehiculeClient = vehiculeClient;
    }

    public CalendrierPrixResponse calendrier(Long vehiculeId, LocalDate debutFenetre, LocalDate finFenetre,
                                             int dureeJours, BigDecimal prixJournalier,
                                             Long agenceRetraitId, Long agenceRetourId) {
        LocalDate premierDepart = debutFenetre.isBefore(LocalDate.now()) ? LocalDate.now() : debutFenetre;
        valider(premierDepart, finFenetre, dureeJours, prixJournalier);
        Long retour = agenceRetourId != null ? agenceRetourId : agenceRetraitId;

        // Une seule lecture en base pour tout le calendrier
        List<Reservation> flotte = flotteService.chargerFlotte();
        List<Reservation> reservationsVehicule = new ArrayList<>(flotte.stream()
                .filter(r -> r.getVehiculeId().equals(vehiculeId) && STATUTS_BLOQUANTS.contains(r.getStatut()))
                .toList());
        // Dates bloquées pour un client de la liste d'attente : la réservation y serait refusée
        demandeAttenteRepository.findBloquantVehicule(vehiculeId, premierDepart,
                finFenetre.plusDays(DUREE_MAX_JOURS), LocalDateTime.now()).forEach(d -> {
            Reservation blocage = new Reservation();
            blocage.setDateDebut(d.getDateDebut());
            blocage.setDateFin(d.getDateFin());
            reservationsVehicule.add(blocage);
        });
        long nbVehicules = flotte.stream().map(Reservation::getVehiculeId).distinct().count();
        VehiculeDto vehiculeInfo = vehiculeClient != null ? vehiculeClient.getVehicule(vehiculeId) : null;
        boolean vehiculeEnPanne = vehiculeInfo != null && vehiculeInfo.statut() != null
                && ("EN_MAINTENANCE".equalsIgnoreCase(vehiculeInfo.statut().trim())
                || "HORS_SERVICE".equalsIgnoreCase(vehiculeInfo.statut().trim()));

        // 1. Une offre par date de départ (la location doit se terminer dans la fenêtre)
        List<Offre> offres = new ArrayList<>();
        for (LocalDate debut = premierDepart;
             !debut.plusDays(dureeJours - 1L).isAfter(finFenetre);
             debut = debut.plusDays(1)) {
            LocalDate fin = debut.plusDays(dureeJours - 1L);
            BigDecimal taux = tauxDemande(flotte, nbVehicules, debut, fin);
            if (vehiculeEnPanne) {
                offres.add(new Offre(debut, fin, false, MOTIF_VEHICULE_INDISPONIBLE, null, null, null, null,
                        taux, niveauDemande(taux), false));
            } else if (estReserve(reservationsVehicule, debut, fin)) {
                offres.add(new Offre(debut, fin, false, MOTIF_DEJA_RESERVE, null, null, null, null,
                        taux, niveauDemande(taux), false));
            } else {
                TarifAllerSimpleResponse t = tarif(flotte, debut, fin, prixJournalier, agenceRetraitId, retour);
                offres.add(new Offre(debut, fin, true, null, t.montantLocation(), t.fraisAllerSimple(),
                        t.montantTotal(), prixParJour(t.montantTotal(), dureeJours), taux, niveauDemande(taux),
                        false));
            }
        }

        // 2. Meilleure offre : la moins chère, puis la moins demandée, puis la plus tôt
        Optional<Offre> meilleure = meilleureOffre(offres);
        List<Offre> offresMarquees = offres.stream()
                .map(o -> meilleure.isPresent() && o == meilleure.get() ? marquerMeilleure(o) : o)
                .toList();
        Offre meilleureMarquee = meilleure.map(CalendrierPrixService::marquerMeilleure).orElse(null);

        // 3. Suggestions : allonger la location depuis la meilleure date pour atteindre un palier de remise
        List<SuggestionDuree> suggestions = meilleure
                .map(m -> suggestions(m, dureeJours, prixJournalier, agenceRetraitId, retour, flotte,
                        reservationsVehicule))
                .orElse(List.of());

        int nbDisponibles = (int) offres.stream().filter(Offre::disponible).count();
        return new CalendrierPrixResponse(vehiculeId, premierDepart, finFenetre, dureeJours,
                prixJournalier.setScale(2, RoundingMode.HALF_UP), agenceRetraitId, retour, nbDisponibles,
                meilleureMarquee, offresMarquees, suggestions, remises());
    }

    // ---------- Étapes ----------

    private static List<RemiseDuree> remises() {
        return PALIERS_REMISE.stream()
                .map(jours -> new RemiseDuree(jours, ReservationService.tauxRemisePourcent(jours)))
                .toList();
    }

    private TarifAllerSimpleResponse tarif(List<Reservation> flotte, LocalDate debut, LocalDate fin,
                                           BigDecimal prixJournalier, Long retrait, Long retour) {
        BigDecimal location = ReservationService.calculerMontant(debut, fin, prixJournalier);
        return flotteService.tarifAvecFlotte(retrait, retour, fin, location, flotte);
    }

    private List<SuggestionDuree> suggestions(Offre base, int dureeJours, BigDecimal prixJournalier,
                                              Long retrait, Long retour, List<Reservation> flotte,
                                              List<Reservation> reservationsVehicule) {
        List<SuggestionDuree> resultat = new ArrayList<>();
        for (int palier : PALIERS_REMISE) {
            if (palier <= dureeJours) {
                continue;
            }
            LocalDate fin = base.dateDebut().plusDays(palier - 1L);
            if (estReserve(reservationsVehicule, base.dateDebut(), fin)) {
                continue;   // le véhicule n'est pas libre assez longtemps
            }
            TarifAllerSimpleResponse t = tarif(flotte, base.dateDebut(), fin, prixJournalier, retrait, retour);
            BigDecimal parJour = prixParJour(t.montantTotal(), palier);
            BigDecimal economie = economiePourcent(base.prixMoyenParJour(), parJour);
            if (economie.signum() > 0) {
                int enPlus = palier - dureeJours;
                resultat.add(new SuggestionDuree(palier, enPlus, base.dateDebut(), fin, t.montantTotal(), parJour,
                        economie, "Ajoutez " + enPlus + " jour" + (enPlus > 1 ? "s" : "") + " : "
                        + parJour + " DT/jour au lieu de " + base.prixMoyenParJour() + " DT/jour (-"
                        + economie + " %)."));
            }
        }
        return resultat;
    }

    // ---------- Calculs (static pour les tests unitaires) ----------

    /** Le véhicule a-t-il une réservation EN_ATTENTE ou CONFIRMEE qui chevauche [debut, fin] ? */
    static boolean estReserve(List<Reservation> reservationsVehicule, LocalDate debut, LocalDate fin) {
        return reservationsVehicule.stream()
                .anyMatch(r -> !r.getDateDebut().isAfter(fin) && !r.getDateFin().isBefore(debut));
    }

    /** Part de la flotte connue déjà réservée sur [debut, fin], en % des jours-véhicules. */
    static BigDecimal tauxDemande(List<Reservation> flotte, long nbVehicules, LocalDate debut, LocalDate fin) {
        long jours = ChronoUnit.DAYS.between(debut, fin) + 1;
        long joursReserves = flotte.stream()
                .mapToLong(r -> StatistiqueService.joursDansPeriode(r.getDateDebut(), r.getDateFin(), debut, fin))
                .sum();
        return StatistiqueService.pourcentage(joursReserves, nbVehicules * jours);
    }

    static NiveauDemande niveauDemande(BigDecimal tauxDemande) {
        if (tauxDemande.compareTo(BigDecimal.valueOf(40)) < 0) {
            return NiveauDemande.FAIBLE;
        }
        return tauxDemande.compareTo(BigDecimal.valueOf(75)) < 0 ? NiveauDemande.MOYENNE : NiveauDemande.FORTE;
    }

    static Optional<Offre> meilleureOffre(List<Offre> offres) {
        return offres.stream()
                .filter(Offre::disponible)
                .min(Comparator.comparing(Offre::montantTotal)
                        .thenComparing(Offre::tauxDemande)
                        .thenComparing(Offre::dateDebut));
    }

    static BigDecimal prixParJour(BigDecimal montant, int jours) {
        return montant.divide(BigDecimal.valueOf(jours), 2, RoundingMode.HALF_UP);
    }

    /** Baisse en % de "nouveau" par rapport à "ancien" (négatif si plus cher). */
    static BigDecimal economiePourcent(BigDecimal ancien, BigDecimal nouveau) {
        if (ancien.signum() == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return ancien.subtract(nouveau).multiply(BigDecimal.valueOf(100)).divide(ancien, 2, RoundingMode.HALF_UP);
    }

    private static Offre marquerMeilleure(Offre o) {
        return new Offre(o.dateDebut(), o.dateFin(), o.disponible(), o.motifIndisponibilite(), o.montantLocation(),
                o.fraisAllerSimple(), o.montantTotal(), o.prixMoyenParJour(), o.tauxDemande(), o.niveauDemande(),
                true);
    }

    private static void valider(LocalDate premierDepart, LocalDate finFenetre, int dureeJours,
                                BigDecimal prixJournalier) {
        if (dureeJours < 1 || dureeJours > DUREE_MAX_JOURS) {
            throw new BadRequestException("duree doit être comprise entre 1 et " + DUREE_MAX_JOURS + " jours");
        }
        if (prixJournalier == null || prixJournalier.signum() <= 0) {
            throw new BadRequestException("prixJournalier doit être > 0");
        }
        if (ChronoUnit.DAYS.between(premierDepart, finFenetre) + 1 > FENETRE_MAX_JOURS) {
            throw new BadRequestException("La fenêtre ne peut pas dépasser " + FENETRE_MAX_JOURS + " jours");
        }
        if (premierDepart.plusDays(dureeJours - 1L).isAfter(finFenetre)) {
            throw new BadRequestException("La fenêtre (à partir du " + premierDepart + ") est trop courte pour "
                    + dureeJours + " jours de location");
        }
    }
}
