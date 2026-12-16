package com.driveaway.reservation.service;

import com.driveaway.reservation.config.ReequilibrageProperties;
import com.driveaway.reservation.dto.flotte.EtatFlotteResponse;
import com.driveaway.reservation.dto.flotte.EtatFlotteResponse.BilanAgence;
import com.driveaway.reservation.dto.flotte.EtatFlotteResponse.SuggestionTransfert;
import com.driveaway.reservation.dto.flotte.TarifAllerSimpleResponse;
import com.driveaway.reservation.dto.flotte.TransfertObligatoire;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.messaging.ReservationProducer;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutAgence;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.ReservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Rééquilibrage de la flotte entre agences.
 * <p>
 * Ce service ne connaît pas la liste des véhicules de vehicule-service : il déduit la position de chaque
 * véhicule de ses réservations. Un véhicule rendu à l'agence B s'y trouve jusqu'à sa location suivante ;
 * un véhicule sans réservation passée est supposé être à l'agence de retrait de sa prochaine réservation.
 */
@Service
@Transactional(readOnly = true)
public class FlotteService {

    private static final Logger log = LoggerFactory.getLogger(FlotteService.class);

    /** Réservations qui déplacent ou bloquent un véhicule (les annulées ne comptent pas). */
    static final Set<StatutReservation> STATUTS_FLOTTE =
            EnumSet.of(StatutReservation.EN_ATTENTE, StatutReservation.CONFIRMEE, StatutReservation.TERMINEE);

    /** Réservations encore à venir, donc pour lesquelles un transfert a du sens. */
    private static final Set<StatutReservation> STATUTS_A_VENIR =
            EnumSet.of(StatutReservation.EN_ATTENTE, StatutReservation.CONFIRMEE);

    /** On remonte un an en arrière pour connaître la dernière agence de retour de chaque véhicule. */
    private static final int HISTORIQUE_JOURS = 365;

    private static final int HORIZON_MAX_JOURS = 90;

    private final ReservationRepository reservationRepository;
    private final ReequilibrageProperties props;
    private final ReservationProducer reservationProducer;

    public FlotteService(ReservationRepository reservationRepository, ReequilibrageProperties props,
                         ReservationProducer reservationProducer) {
        this.reservationRepository = reservationRepository;
        this.props = props;
        this.reservationProducer = reservationProducer;
    }

    // =====================================================================
    // API du service
    // =====================================================================

    /** Bilan de chaque agence le soir de "date" + transferts conseillés. */
    public EtatFlotteResponse etat(LocalDate date, Integer horizonJours) {
        int horizon = horizon(horizonJours);
        LocalDate aujourdhui = LocalDate.now();
        List<BilanAgence> bilans = bilan(charger(null), date, horizon, props.seuilExcedent(), aujourdhui);
        return new EtatFlotteResponse(date, horizon, bilans, suggestions(bilans));
    }

    /** Transferts obligatoires dont la date limite tombe dans les "horizonJours" prochains jours. */
    public List<TransfertObligatoire> transfertsObligatoires(Integer horizonJours) {
        LocalDate aujourdhui = LocalDate.now();
        return transferts(charger(null), aujourdhui, aujourdhui.plusDays(horizon(horizonJours)),
                props.delaiUrgenceJours());
    }

    /** Devis d'aller simple pour une location envisagée (avant de créer la réservation). */
    public TarifAllerSimpleResponse devisAllerSimple(Long agenceRetraitId, Long agenceRetourId,
                                                     LocalDate dateDebut, LocalDate dateFin,
                                                     BigDecimal prixJournalier) {
        if (dateFin.isBefore(dateDebut)) {
            throw new BadRequestException("dateFin doit être supérieure ou égale à dateDebut");
        }
        if (prixJournalier == null || prixJournalier.signum() <= 0) {
            throw new BadRequestException("prixJournalier doit être > 0");
        }
        BigDecimal location = ReservationService.calculerMontant(dateDebut, dateFin, prixJournalier);
        return tarifAllerSimple(agenceRetraitId, agenceRetourId, dateFin, location, null);
    }

    /**
     * Frais d'aller simple selon la situation de l'agence de retour le jour du retour.
     *
     * @param reservationExclueId réservation à ignorer dans le calcul (celle qu'on est en train de modifier)
     */
    public TarifAllerSimpleResponse tarifAllerSimple(Long agenceRetraitId, Long agenceRetourId, LocalDate dateRetour,
                                                     BigDecimal montantLocation, Long reservationExclueId) {
        boolean memeAgence = agenceRetourId == null || agenceRetourId.equals(agenceRetraitId);
        return tarifAvecFlotte(agenceRetraitId, agenceRetourId, dateRetour, montantLocation,
                memeAgence ? List.of() : charger(reservationExclueId));
    }

    /**
     * Même calcul, avec des réservations déjà chargées (chargerFlotte) : évite de relire la base
     * quand on calcule le tarif pour beaucoup de dates (calendrier des prix).
     */
    TarifAllerSimpleResponse tarifAvecFlotte(Long agenceRetraitId, Long agenceRetourId, LocalDate dateRetour,
                                             BigDecimal montantLocation, List<Reservation> flotte) {
        BigDecimal location = montantLocation.setScale(2, RoundingMode.HALF_UP);
        if (agenceRetourId == null || agenceRetourId.equals(agenceRetraitId)) {
            BigDecimal zero = BigDecimal.ZERO.setScale(2);
            return new TarifAllerSimpleResponse(agenceRetraitId, agenceRetraitId, dateRetour, null, location, zero,
                    location, "Retour dans l'agence de retrait : pas de frais d'aller simple.");
        }

        StatutAgence statut = statutAgence(flotte, agenceRetourId, dateRetour,
                props.horizonJours(), props.seuilExcedent(), LocalDate.now());
        BigDecimal frais = calculerFraisAllerSimple(statut, location, props);
        String explication = switch (statut) {
            case DEFICIT -> "L'agence " + agenceRetourId + " manque de véhicules : en y rendant le véhicule, vous "
                    + "aidez à rééquilibrer la flotte. Bonus de " + props.bonusDeficitPourcent() + " % ("
                    + frais.negate() + " DT).";
            case EQUILIBRE -> "Aller simple vers l'agence " + agenceRetourId + " : forfait standard de "
                    + frais + " DT.";
            case EXCEDENT -> "L'agence " + agenceRetourId + " a déjà trop de véhicules : forfait majoré de "
                    + frais + " DT (le véhicule devra être ramené par l'agence).";
        };
        return new TarifAllerSimpleResponse(agenceRetraitId, agenceRetourId, dateRetour, statut, location, frais,
                location.add(frais), explication);
    }

    /**
     * Alerte automatique : chaque jour à 7 h, un événement "flotte.transfert" est publié pour chaque
     * transfert URGENT (à faire dans le délai d'urgence), pour que les agences organisent le convoyage.
     *
     * @return le nombre de transferts urgents signalés
     */
    @Scheduled(cron = "0 0 7 * * *")
    public int signalerTransfertsUrgents() {
        LocalDate aujourdhui = LocalDate.now();
        List<TransfertObligatoire> urgents = transferts(charger(null), aujourdhui,
                aujourdhui.plusDays(props.delaiUrgenceJours()), props.delaiUrgenceJours());
        ApresCommit.executer(() -> urgents.forEach(reservationProducer::publierTransfertRequis));
        if (!urgents.isEmpty()) {
            log.info("{} transfert(s) de véhicule urgent(s) signalé(s)", urgents.size());
        }
        return urgents.size();
    }

    // =====================================================================
    // Algorithmes (static : testables sans base de données)
    // =====================================================================

    /**
     * Période d'immobilisation d'un véhicule pour une réservation.
     * Une réservation CONFIRMEE dont la fin prévue est passée (véhicule pas encore rendu) est
     * considérée comme se terminant aujourd'hui.
     */
    record Periode(Reservation reservation, LocalDate debut, LocalDate fin) {
        static Periode de(Reservation r, LocalDate aujourdhui) {
            LocalDate fin = r.getDateFin();
            if (r.getStatut() == StatutReservation.CONFIRMEE && fin.isBefore(aujourdhui)) {
                fin = aujourdhui;
            }
            return new Periode(r, r.getDateDebut(), fin);
        }
    }

    /** Périodes de chaque véhicule, triées par date de début. */
    static Map<Long, List<Periode>> periodesParVehicule(List<Reservation> reservations, LocalDate aujourdhui) {
        return reservations.stream()
                .map(r -> Periode.de(r, aujourdhui))
                .sorted(Comparator.comparing(Periode::debut))
                .collect(Collectors.groupingBy(p -> p.reservation().getVehiculeId(), HashMap::new,
                        Collectors.toList()));
    }

    /**
     * Agence où se trouve le véhicule le soir du jour "date", ou null s'il est en location ce soir-là.
     * Le jour du départ, le véhicule est parti ; le jour du retour, il est revenu (à l'agence de retour).
     */
    static Long positionLeSoir(List<Periode> periodesTriees, LocalDate date) {
        Periode derniere = null;
        for (Periode p : periodesTriees) {
            if (!p.debut().isAfter(date) && date.isBefore(p.fin())) {
                return null;                                   // en location
            }
            if (!p.fin().isAfter(date)) {
                derniere = p;                                  // location terminée avant ou ce jour-là
            }
        }
        if (derniere != null) {
            return derniere.reservation().getAgenceRetourId();
        }
        // Aucune location passée : on suppose le véhicule déjà à l'agence de sa prochaine location
        return periodesTriees.stream()
                .filter(p -> p.debut().isAfter(date))
                .findFirst()
                .map(p -> p.reservation().getAgenceRetraitId())
                .orElse(null);
    }

    /**
     * Bilan de chaque agence : véhicules présents le soir de "date", puis simulation jour par jour
     * sur ]date, date + horizon] (départs le matin, retours le soir) pour trouver le stock minimum.
     */
    static List<BilanAgence> bilan(List<Reservation> reservations, LocalDate date, int horizonJours,
                                   int seuilExcedent, LocalDate aujourdhui) {
        LocalDate finHorizon = date.plusDays(horizonJours);
        Set<Long> agences = new TreeSet<>();
        Map<Long, Long> presents = new HashMap<>();
        Map<Long, Map<LocalDate, Long>> retours = new HashMap<>();   // agence -> jour -> nombre
        Map<Long, Map<LocalDate, Long>> departs = new HashMap<>();

        for (List<Periode> periodes : periodesParVehicule(reservations, aujourdhui).values()) {
            Long position = positionLeSoir(periodes, date);
            if (position != null) {
                presents.merge(position, 1L, Long::sum);
            }
            for (Periode p : periodes) {
                Reservation r = p.reservation();
                agences.add(r.getAgenceRetraitId());
                agences.add(r.getAgenceRetourId());
                if (p.debut().isAfter(date) && !p.debut().isAfter(finHorizon)) {
                    departs.computeIfAbsent(r.getAgenceRetraitId(), k -> new HashMap<>())
                            .merge(p.debut(), 1L, Long::sum);
                }
                if (p.fin().isAfter(date) && !p.fin().isAfter(finHorizon)) {
                    retours.computeIfAbsent(r.getAgenceRetourId(), k -> new HashMap<>())
                            .merge(p.fin(), 1L, Long::sum);
                }
            }
        }

        List<BilanAgence> bilans = new ArrayList<>();
        for (Long agence : agences) {
            long nbPresents = presents.getOrDefault(agence, 0L);
            Map<LocalDate, Long> retoursParJour = retours.getOrDefault(agence, Map.of());
            Map<LocalDate, Long> departsParJour = departs.getOrDefault(agence, Map.of());

            long stock = nbPresents;
            long stockMinimum = nbPresents;
            for (LocalDate jour = date.plusDays(1); !jour.isAfter(finHorizon); jour = jour.plusDays(1)) {
                stock -= departsParJour.getOrDefault(jour, 0L);     // le matin, les clients partent
                stockMinimum = Math.min(stockMinimum, stock);
                stock += retoursParJour.getOrDefault(jour, 0L);     // le soir, les véhicules reviennent
            }
            long nbRetours = retoursParJour.values().stream().mapToLong(Long::longValue).sum();
            long nbDeparts = departsParJour.values().stream().mapToLong(Long::longValue).sum();
            bilans.add(new BilanAgence(agence, nbPresents, nbRetours, nbDeparts, stockMinimum,
                    statutSelonSolde(stockMinimum, seuilExcedent)));
        }
        return bilans;
    }

    /** Stock minimum négatif : DEFICIT ; au moins seuilExcedent véhicules jamais utilisés : EXCEDENT. */
    static StatutAgence statutSelonSolde(long stockMinimum, int seuilExcedent) {
        if (stockMinimum < 0) {
            return StatutAgence.DEFICIT;
        }
        return stockMinimum >= seuilExcedent ? StatutAgence.EXCEDENT : StatutAgence.EQUILIBRE;
    }

    /** Situation d'une agence ; une agence encore jamais utilisée est EQUILIBRE (stock 0). */
    static StatutAgence statutAgence(List<Reservation> reservations, Long agenceId, LocalDate date,
                                     int horizonJours, int seuilExcedent, LocalDate aujourdhui) {
        return bilan(reservations, date, horizonJours, seuilExcedent, aujourdhui).stream()
                .filter(b -> b.agenceId().equals(agenceId))
                .map(BilanAgence::statut)
                .findFirst()
                .orElse(statutSelonSolde(0, seuilExcedent));
    }

    /**
     * Transferts conseillés : les agences en EXCEDENT cèdent leurs véhicules en trop aux agences
     * en DEFICIT, en servant d'abord les plus gros manques avec les plus gros surplus.
     */
    static List<SuggestionTransfert> suggestions(List<BilanAgence> bilans) {
        List<long[]> surplus = new ArrayList<>();   // [agenceId, véhicules cessibles]
        List<long[]> manques = new ArrayList<>();   // [agenceId, véhicules manquants]
        for (BilanAgence b : bilans) {
            if (b.statut() == StatutAgence.EXCEDENT) {
                surplus.add(new long[]{b.agenceId(), b.stockMinimumPrevu()});
            } else if (b.statut() == StatutAgence.DEFICIT) {
                manques.add(new long[]{b.agenceId(), -b.stockMinimumPrevu()});
            }
        }
        surplus.sort((a, b) -> Long.compare(b[1], a[1]));
        manques.sort((a, b) -> Long.compare(b[1], a[1]));

        List<SuggestionTransfert> suggestions = new ArrayList<>();
        int i = 0;
        for (long[] manque : manques) {
            while (manque[1] > 0 && i < surplus.size()) {
                long[] source = surplus.get(i);
                long nombre = Math.min(manque[1], source[1]);
                suggestions.add(new SuggestionTransfert(source[0], manque[0], nombre));
                manque[1] -= nombre;
                source[1] -= nombre;
                if (source[1] == 0) {
                    i++;
                }
            }
        }
        return suggestions;
    }

    /**
     * Transferts obligatoires : pour chaque véhicule, deux réservations qui se suivent alors que
     * l'agence de retour de la première n'est pas l'agence de retrait de la seconde.
     * Seules les réservations suivantes à venir dont le départ est dans [aujourdhui, jusquA] comptent.
     */
    static List<TransfertObligatoire> transferts(List<Reservation> reservations, LocalDate aujourdhui,
                                                 LocalDate jusquA, int delaiUrgenceJours) {
        List<TransfertObligatoire> resultat = new ArrayList<>();
        for (Map.Entry<Long, List<Periode>> e : periodesParVehicule(reservations, aujourdhui).entrySet()) {
            List<Periode> periodes = e.getValue();
            for (int k = 1; k < periodes.size(); k++) {
                Reservation precedente = periodes.get(k - 1).reservation();
                Reservation suivante = periodes.get(k).reservation();
                boolean aVenir = STATUTS_A_VENIR.contains(suivante.getStatut())
                        && !suivante.getDateDebut().isBefore(aujourdhui)
                        && !suivante.getDateDebut().isAfter(jusquA);
                if (aVenir && !Objects.equals(precedente.getAgenceRetourId(), suivante.getAgenceRetraitId())) {
                    long joursRestants = ChronoUnit.DAYS.between(aujourdhui, suivante.getDateDebut());
                    resultat.add(new TransfertObligatoire(e.getKey(),
                            precedente.getAgenceRetourId(), suivante.getAgenceRetraitId(),
                            periodes.get(k - 1).fin(), suivante.getDateDebut(),
                            precedente.getIdReservation(), suivante.getIdReservation(),
                            joursRestants, joursRestants <= delaiUrgenceJours));
                }
            }
        }
        resultat.sort(Comparator.comparing(TransfertObligatoire::avantLe)
                .thenComparing(TransfertObligatoire::vehiculeId));
        return resultat;
    }

    /** DEFICIT : bonus (montant négatif) ; EQUILIBRE : forfait standard ; EXCEDENT : forfait majoré. */
    static BigDecimal calculerFraisAllerSimple(StatutAgence statut, BigDecimal montantLocation,
                                               ReequilibrageProperties props) {
        return switch (statut) {
            case DEFICIT -> montantLocation
                    .multiply(BigDecimal.valueOf(props.bonusDeficitPourcent()))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                    .negate();
            case EQUILIBRE -> props.forfaitStandard().setScale(2, RoundingMode.HALF_UP);
            case EXCEDENT -> props.forfaitExcedent().setScale(2, RoundingMode.HALF_UP);
        };
    }

    // =====================================================================
    // Helpers
    // =====================================================================

    /** Réservations utiles au suivi de la flotte (EN_ATTENTE, CONFIRMEE, TERMINEE de moins d'un an). */
    List<Reservation> chargerFlotte() {
        return charger(null);
    }

    private List<Reservation> charger(Long reservationExclueId) {
        LocalDate depuis = LocalDate.now().minusDays(HISTORIQUE_JOURS);
        return reservationRepository.findByStatutInAndDateFinGreaterThanEqual(STATUTS_FLOTTE, depuis).stream()
                .filter(r -> !r.getIdReservation().equals(reservationExclueId))
                .toList();
    }

    private int horizon(Integer horizonJours) {
        int h = horizonJours != null ? horizonJours : props.horizonJours();
        if (h < 1 || h > HORIZON_MAX_JOURS) {
            throw new BadRequestException("horizon doit être compris entre 1 et " + HORIZON_MAX_JOURS + " jours");
        }
        return h;
    }
}
