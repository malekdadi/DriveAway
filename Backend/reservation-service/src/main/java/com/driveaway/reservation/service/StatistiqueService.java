package com.driveaway.reservation.service;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.dto.ChiffreAffairesResponse;
import com.driveaway.reservation.dto.statistiques.AnnulationsResponse;
import com.driveaway.reservation.dto.statistiques.ChiffreAffairesMensuelResponse;
import com.driveaway.reservation.dto.statistiques.DureeLocationResponse;
import com.driveaway.reservation.dto.statistiques.OccupationResponse;
import com.driveaway.reservation.dto.statistiques.ResumeStatistiquesResponse;
import com.driveaway.reservation.dto.statistiques.VehiculesRentablesResponse;
import com.driveaway.reservation.exception.BadRequestException;
import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.MotifAnnulation;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutContrat;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.ContratRepository;
import com.driveaway.reservation.repository.ReservationRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Indicateurs du tableau de bord (lecture seule). */
@Service
@Transactional(readOnly = true)
public class StatistiqueService {

    /** Réservations qui occupent réellement le véhicule (les EN_ATTENTE ne sont pas encore sûres). */
    private static final Set<StatutReservation> STATUTS_OCCUPATION =
            EnumSet.of(StatutReservation.CONFIRMEE, StatutReservation.TERMINEE);

    static final String MOTIF_NON_RENSEIGNE = "NON_RENSEIGNE";

    private final ReservationRepository reservationRepository;
    private final ContratRepository contratRepository;
    private final VehiculeClient vehiculeClient;

    public StatistiqueService(ReservationRepository reservationRepository, ContratRepository contratRepository,
                              VehiculeClient vehiculeClient) {
        this.reservationRepository = reservationRepository;
        this.contratRepository = contratRepository;
        this.vehiculeClient = vehiculeClient;
    }

    // ---------- 1. Taux d'occupation ----------

    public OccupationResponse occupation(LocalDate debut, LocalDate fin) {
        verifierPeriode(debut, fin);
        long joursPeriode = ChronoUnit.DAYS.between(debut, fin) + 1;
        List<Reservation> reservations = reservationRepository.findChevauchantPeriode(STATUTS_OCCUPATION, debut, fin);

        // Cumuls par véhicule et par agence de retrait
        Map<Long, long[]> parVehicule = new LinkedHashMap<>();        // vehiculeId -> [réservations, jours]
        Map<Long, long[]> parAgence = new LinkedHashMap<>();          // agenceId   -> [réservations, jours]
        Map<Long, Set<Long>> vehiculesParAgence = new HashMap<>();
        for (Reservation r : reservations) {
            long jours = joursDansPeriode(r.getDateDebut(), r.getDateFin(), debut, fin);
            cumuler(parVehicule, r.getVehiculeId(), jours);
            cumuler(parAgence, r.getAgenceRetraitId(), jours);
            vehiculesParAgence.computeIfAbsent(r.getAgenceRetraitId(), k -> new HashSet<>()).add(r.getVehiculeId());
        }

        List<OccupationResponse.ParVehicule> vehicules = parVehicule.entrySet().stream()
                .map(e -> new OccupationResponse.ParVehicule(e.getKey(), e.getValue()[0], e.getValue()[1],
                        pourcentage(e.getValue()[1], joursPeriode)))
                .sorted(Comparator.comparing(OccupationResponse.ParVehicule::tauxOccupation).reversed())
                .toList();

        List<OccupationResponse.ParAgence> agences = parAgence.entrySet().stream()
                .map(e -> {
                    long nbVehicules = vehiculesParAgence.get(e.getKey()).size();
                    return new OccupationResponse.ParAgence(e.getKey(), nbVehicules, e.getValue()[0],
                            e.getValue()[1], pourcentage(e.getValue()[1], nbVehicules * joursPeriode));
                })
                .sorted(Comparator.comparing(OccupationResponse.ParAgence::tauxOccupation).reversed())
                .toList();

        // Taux global sur toute la flotte (véhicules jamais loués compris), connue par vehicule-service ;
        // si le service ne répond pas, seuls les véhicules réservés sur la période sont comptés.
        long nbVehiculesFlotte = tailleFlotte(vehicules.stream().map(OccupationResponse.ParVehicule::vehiculeId)
                .collect(java.util.stream.Collectors.toSet()));
        long joursLouesTotal = vehicules.stream().mapToLong(OccupationResponse.ParVehicule::joursLoues).sum();
        BigDecimal tauxGlobal = pourcentage(joursLouesTotal, nbVehiculesFlotte * joursPeriode);
        return new OccupationResponse(debut, fin, joursPeriode, nbVehiculesFlotte, tauxGlobal, vehicules, agences);
    }

    /** Véhicules de vehicule-service, plus ceux réservés qui n'y figureraient pas ; à défaut, les réservés seuls. */
    private long tailleFlotte(Set<Long> vehiculesReserves) {
        List<VehiculeDto> flotte;
        try {
            flotte = vehiculeClient.listerVehicules();   // null = vehicule-service indisponible (fallback)
        } catch (RuntimeException e) {
            flotte = null;
        }
        if (flotte == null) {
            return vehiculesReserves.size();
        }
        Set<Long> tous = new HashSet<>(vehiculesReserves);
        flotte.stream().map(VehiculeDto::idVehicule).filter(java.util.Objects::nonNull).forEach(tous::add);
        return tous.size();
    }

    // ---------- 2. Véhicules les plus rentables ----------

    public VehiculesRentablesResponse vehiculesRentables(LocalDate debut, LocalDate fin, int limite) {
        verifierPeriode(debut, fin);
        if (limite < 1 || limite > 100) {
            throw new BadRequestException("limite doit être comprise entre 1 et 100");
        }
        BigDecimal total = contratRepository.sommeMontantFinal(StatutContrat.TERMINE, debut, fin);
        List<ContratRepository.ChiffreParVehicule> lignes = contratRepository
                .chiffreParVehicule(StatutContrat.TERMINE, debut, fin, PageRequest.of(0, limite));

        List<VehiculesRentablesResponse.VehiculeRentable> classement = new ArrayList<>();
        int rang = 1;
        for (ContratRepository.ChiffreParVehicule l : lignes) {
            BigDecimal ca = l.getChiffreAffaires().setScale(2, RoundingMode.HALF_UP);
            classement.add(new VehiculesRentablesResponse.VehiculeRentable(
                    rang++, l.getVehiculeId(), l.getNombreLocations(), ca,
                    ca.divide(BigDecimal.valueOf(l.getNombreLocations()), 2, RoundingMode.HALF_UP),
                    pourcentage(ca, total)));
        }
        return new VehiculesRentablesResponse(debut, fin, total.setScale(2, RoundingMode.HALF_UP), classement);
    }

    // ---------- 3. Durée moyenne d'une location ----------

    public DureeLocationResponse dureeLocations(LocalDate debut, LocalDate fin) {
        verifierPeriode(debut, fin);
        List<Contrat> contrats = contratRepository
                .findByStatutAndDateRetourEffectiveBetween(StatutContrat.TERMINE, debut, fin);

        long joursTotal = 0;
        long nbRetards = 0;
        long joursRetardTotal = 0;
        for (Contrat c : contrats) {
            joursTotal += dureeLocation(c.getDateDebutEffective(), c.getDateRetourEffective());
            long retard = Math.max(0, ChronoUnit.DAYS.between(c.getDateFinPrevue(), c.getDateRetourEffective()));
            if (retard > 0) {
                nbRetards++;
                joursRetardTotal += retard;
            }
        }
        return new DureeLocationResponse(debut, fin, contrats.size(),
                moyenne(joursTotal, contrats.size()),
                nbRetards, pourcentage(nbRetards, contrats.size()),
                moyenne(joursRetardTotal, nbRetards));
    }

    // ---------- 4. Taux d'annulation ----------

    public AnnulationsResponse annulations(LocalDate debut, LocalDate fin) {
        verifierPeriode(debut, fin);
        LocalDateTime de = debut.atStartOfDay();
        LocalDateTime a = fin.plusDays(1).atStartOfDay();   // borne exclue : toute la journée "fin" compte

        long creees = reservationRepository.countByDateReservationGreaterThanEqualAndDateReservationLessThan(de, a);

        // Tous les motifs apparaissent, même à 0, dans un ordre stable
        Map<String, long[]> nombres = new LinkedHashMap<>();
        Map<String, BigDecimal> frais = new LinkedHashMap<>();
        for (MotifAnnulation m : MotifAnnulation.values()) {
            nombres.put(m.name(), new long[]{0});
            frais.put(m.name(), BigDecimal.ZERO);
        }
        for (ReservationRepository.AnnulationsParMotif l : reservationRepository.compterAnnulationsParMotif(de, a)) {
            String motif = l.getMotif() != null ? l.getMotif().name() : MOTIF_NON_RENSEIGNE;
            nombres.computeIfAbsent(motif, k -> new long[]{0})[0] += l.getNombre();
            frais.merge(motif, l.getFrais(), BigDecimal::add);
        }

        long annulees = nombres.values().stream().mapToLong(n -> n[0]).sum();
        BigDecimal fraisTotal = frais.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        List<AnnulationsResponse.ParMotif> parMotif = nombres.entrySet().stream()
                .map(e -> new AnnulationsResponse.ParMotif(e.getKey(), e.getValue()[0],
                        pourcentage(e.getValue()[0], annulees),
                        frais.get(e.getKey()).setScale(2, RoundingMode.HALF_UP)))
                .toList();
        return new AnnulationsResponse(debut, fin, creees, annulees, pourcentage(annulees, creees),
                fraisTotal, parMotif);
    }

    // ---------- 5. Chiffre d'affaires mensuel ----------

    public ChiffreAffairesMensuelResponse chiffreAffairesMensuel(int annee) {
        if (annee < 2000 || annee > 2100) {
            throw new BadRequestException("annee invalide : " + annee);
        }
        List<Contrat> contrats = contratRepository.findByStatutAndDateRetourEffectiveBetween(
                StatutContrat.TERMINE, LocalDate.of(annee, 1, 1), LocalDate.of(annee, 12, 31));

        long[] nombres = new long[12];
        BigDecimal[] montants = new BigDecimal[12];
        Arrays.fill(montants, BigDecimal.ZERO);
        for (Contrat c : contrats) {
            int i = c.getDateRetourEffective().getMonthValue() - 1;
            nombres[i]++;
            if (c.getMontantFinal() != null) {
                montants[i] = montants[i].add(c.getMontantFinal());
            }
        }

        List<ChiffreAffairesMensuelResponse.Mois> mois = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < 12; i++) {
            mois.add(new ChiffreAffairesMensuelResponse.Mois(i + 1,
                    Month.of(i + 1).getDisplayName(TextStyle.FULL, Locale.FRENCH),
                    nombres[i], montants[i].setScale(2, RoundingMode.HALF_UP)));
            total = total.add(montants[i]);
        }
        return new ChiffreAffairesMensuelResponse(annee, contrats.size(),
                total.setScale(2, RoundingMode.HALF_UP), mois);
    }

    // ---------- Résumé ----------

    public ResumeStatistiquesResponse resume(LocalDate debut, LocalDate fin) {
        verifierPeriode(debut, fin);
        ChiffreAffairesResponse ca = new ChiffreAffairesResponse(debut, fin,
                contratRepository.compterParPeriode(StatutContrat.TERMINE, debut, fin),
                contratRepository.sommeMontantFinal(StatutContrat.TERMINE, debut, fin)
                        .setScale(2, RoundingMode.HALF_UP));
        return new ResumeStatistiquesResponse(debut, fin, ca,
                occupation(debut, fin),
                vehiculesRentables(debut, fin, 5),
                dureeLocations(debut, fin),
                annulations(debut, fin));
    }

    // ---------- Calculs (static pour les tests unitaires) ----------

    /** Nombre de jours de [resDebut, resFin] compris dans [debut, fin] (bornes incluses, 0 si disjoints). */
    static long joursDansPeriode(LocalDate resDebut, LocalDate resFin, LocalDate debut, LocalDate fin) {
        LocalDate de = resDebut.isAfter(debut) ? resDebut : debut;
        LocalDate a = resFin.isBefore(fin) ? resFin : fin;
        return a.isBefore(de) ? 0 : ChronoUnit.DAYS.between(de, a) + 1;
    }

    /** Durée d'une location en jours, départ et retour inclus (même jour = 1 jour). */
    static long dureeLocation(LocalDate depart, LocalDate retour) {
        return ChronoUnit.DAYS.between(depart, retour) + 1;
    }

    /** partie / total × 100, arrondi à 2 décimales et plafonné à 100 % ; 0 si total = 0. */
    static BigDecimal pourcentage(long partie, long total) {
        return pourcentage(BigDecimal.valueOf(partie), BigDecimal.valueOf(total));
    }

    static BigDecimal pourcentage(BigDecimal partie, BigDecimal total) {
        if (total == null || total.signum() == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        BigDecimal p = partie.multiply(BigDecimal.valueOf(100)).divide(total, 2, RoundingMode.HALF_UP);
        BigDecimal cent = BigDecimal.valueOf(100).setScale(2);
        return p.compareTo(cent) > 0 ? cent : p;
    }

    /** somme / nombre arrondi à 2 décimales ; 0 si nombre = 0. */
    static BigDecimal moyenne(long somme, long nombre) {
        if (nombre == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return BigDecimal.valueOf(somme).divide(BigDecimal.valueOf(nombre), 2, RoundingMode.HALF_UP);
    }

    private static void cumuler(Map<Long, long[]> cumuls, Long cle, long jours) {
        long[] c = cumuls.computeIfAbsent(cle, k -> new long[2]);
        c[0]++;
        c[1] += jours;
    }

    private static void verifierPeriode(LocalDate debut, LocalDate fin) {
        if (fin.isBefore(debut)) {
            throw new BadRequestException("fin doit être postérieure ou égale à debut");
        }
        if (ChronoUnit.DAYS.between(debut, fin) > 366 * 5) {
            throw new BadRequestException("La période ne peut pas dépasser 5 ans");
        }
    }
}
