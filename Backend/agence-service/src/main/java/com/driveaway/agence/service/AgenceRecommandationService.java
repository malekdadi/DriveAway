package com.driveaway.agence.service;

import com.driveaway.agence.dto.AgenceRecommandationResponse;
import com.driveaway.agence.dto.AgenceResponse;
import com.driveaway.agence.dto.CritereScoreDto;
import com.driveaway.agence.dto.PointRetraitResponse;
import com.driveaway.agence.exception.BadRequestException;
import com.driveaway.agence.mapper.AgenceMapper;
import com.driveaway.agence.model.Agence;
import com.driveaway.agence.model.PointRetrait;
import com.driveaway.agence.model.StatutAgence;
import com.driveaway.agence.model.TypePointRetrait;
import com.driveaway.agence.repository.AgenceRepository;
import com.driveaway.agence.repository.PointRetraitRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Moteur de recommandation intelligente d'agence (Score /100 transparent) basé sur 5 critères :
 * 1) Proximité GPS (30 pts)
 * 2) Ouverture au créneau demandé (25 pts)
 * 3) Flotte disponible en direct via OpenFeign vehicule-service (20 pts)
 * 4) Capacité active & adéquation type de point (15 pts)
 * 5) Compatibilité retour inter-villes (10 pts)
 */
@Service
public class AgenceRecommandationService {

    private final AgenceService agenceService;
    private final AgenceRepository agenceRepository;
    private final PointRetraitRepository pointRetraitRepository;

    public AgenceRecommandationService(AgenceService agenceService,
                                       AgenceRepository agenceRepository,
                                       PointRetraitRepository pointRetraitRepository) {
        this.agenceService = agenceService;
        this.agenceRepository = agenceRepository;
        this.pointRetraitRepository = pointRetraitRepository;
    }

    @Transactional(readOnly = true)
    public List<AgenceRecommandationResponse> recommander(Double latitude,
                                                          Double longitude,
                                                          LocalDateTime dateHeure,
                                                          boolean autreVille,
                                                          TypePointRetrait typePointPrefere,
                                                          int limit) {
        if ((latitude == null) != (longitude == null)) {
            throw new BadRequestException("La latitude et la longitude doivent être fournies ensemble.");
        }
        if (latitude != null && (latitude < -90.0 || latitude > 90.0)) {
            throw new BadRequestException("La latitude doit être comprise entre -90 et 90.");
        }
        if (longitude != null && (longitude < -180.0 || longitude > 180.0)) {
            throw new BadRequestException("La longitude doit être comprise entre -180 et 180.");
        }
        if (limit < 1 || limit > 12) {
            throw new BadRequestException("Le paramètre limit doit être compris entre 1 et 12.");
        }

        LocalDateTime targetTime = dateHeure != null ? dateHeure : LocalDateTime.now(AgenceService.TUNIS_ZONE);
        List<Agence> candidates = agenceRepository.findAll(Sort.by("id").ascending()).stream()
                .filter(a -> a.getStatut() == StatutAgence.ACTIVE)
                .toList();

        AgenceService.VehiculeFetchResult fleet = agenceService.fetchAvailableVehiclesSnapshot();
        int availableCars = fleet.vehicules().size();
        boolean degraded = fleet.modeDegrade();

        List<ScoredAgency> scored = new ArrayList<>();
        for (Agence agence : candidates) {
            List<PointRetrait> points = pointRetraitRepository.findByAgenceIdOrderByIdAsc(agence.getId());
            List<PointRetrait> activePoints = points.stream()
                    .filter(p -> Boolean.TRUE.equals(p.getActif()))
                    .toList();

            List<CritereScoreDto> criteres = new ArrayList<>(5);

            // 1. Proximite GPS (30 pts)
            Double distanceKm = null;
            int proxPts;
            String proxDetail;
            if (latitude != null && longitude != null && agence.getLatitude() != null && agence.getLongitude() != null) {
                distanceKm = round1(agenceService.computeHaversineKm(latitude, longitude, agence.getLatitude(), agence.getLongitude()));
                if (distanceKm <= 5.0) proxPts = 30;
                else if (distanceKm <= 15.0) proxPts = 26;
                else if (distanceKm <= 35.0) proxPts = 21;
                else if (distanceKm <= 80.0) proxPts = 15;
                else if (distanceKm <= 160.0) proxPts = 9;
                else proxPts = 4;
                proxDetail = distanceKm + " km de votre position";
            } else {
                proxPts = 18;
                proxDetail = "Position GPS non précisée (score neutre)";
            }
            criteres.add(new CritereScoreDto("Proximité GPS", proxPts, 30, proxDetail));

            // 2. Ouverture au creneau demande (25 pts)
            AgenceService.OpeningEvaluation opening = agenceService.evaluateOpeningStatus(agence, targetTime);
            int openPts;
            if (Boolean.TRUE.equals(agence.getOuvert24h())) {
                openPts = 25;
            } else if (opening.ouverte()) {
                openPts = 22;
            } else {
                openPts = 4;
            }
            criteres.add(new CritereScoreDto("Ouverture au créneau", openPts, 25, opening.raison()));

            // 3. Flotte disponible en direct (20 pts, via OpenFeign vehicule-service)
            int fleetPts;
            String fleetDetail;
            if (degraded) {
                fleetPts = 12;
                fleetDetail = "Mode dégradé (vehicule-service hors ligne)";
            } else if (availableCars >= 5) {
                fleetPts = 20;
                fleetDetail = availableCars + " véhicules disponibles sur le réseau";
            } else if (availableCars >= 2) {
                fleetPts = 16;
                fleetDetail = availableCars + " véhicules disponibles";
            } else if (availableCars == 1) {
                fleetPts = 11;
                fleetDetail = "1 véhicule disponible";
            } else {
                fleetPts = 4;
                fleetDetail = "Flotte actuellement très sollicitée";
            }
            criteres.add(new CritereScoreDto("Flotte disponible", fleetPts, 20, fleetDetail));

            // 4. Capacite active & type de point (15 pts)
            int totalCap = activePoints.stream().mapToInt(p -> p.getCapaciteMax() != null ? p.getCapaciteMax() : 0).sum();
            boolean matchesType = typePointPrefere != null
                    && activePoints.stream().anyMatch(p -> p.getTypePoint() == typePointPrefere);

            int typePts = typePointPrefere == null ? (activePoints.size() >= 2 ? 8 : 6) : (matchesType ? 8 : 1);
            int capPts = totalCap >= 40 ? 7 : totalCap >= 20 ? 5 : totalCap > 0 ? 3 : 0;
            int infraPts = Math.min(15, typePts + capPts);
            String infraDetail = activePoints.size() + " point(s) actif(s) · " + totalCap + " places"
                    + (typePointPrefere != null ? (matchesType ? " · type " + typePointPrefere + " disponible" : " · autre type") : "");
            criteres.add(new CritereScoreDto("Capacité & points", infraPts, 15, infraDetail));

            // 5. Compatibilite retour inter-villes (10 pts)
            boolean hasOneWay = activePoints.stream()
                    .anyMatch(p -> Boolean.TRUE.equals(p.getRetourAutorise()) && Boolean.TRUE.equals(p.getAutreVilleAutorise()));
            int oneWayPts;
            String oneWayDetail;
            if (autreVille) {
                oneWayPts = hasOneWay ? 10 : 0;
                oneWayDetail = hasOneWay ? "Retour inter-villes autorisé" : "Retour inter-villes non supporté";
            } else {
                oneWayPts = hasOneWay ? 10 : 6;
                oneWayDetail = hasOneWay ? "Aller-simple compatible (flexibilité maximale)" : "Retour même agence";
            }
            criteres.add(new CritereScoreDto("Retour inter-villes", oneWayPts, 10, oneWayDetail));

            int scoreTotal = Math.min(100, proxPts + openPts + fleetPts + infraPts + oneWayPts);

            PointRetrait bestPoint = activePoints.stream()
                    .max(Comparator
                            .comparing((PointRetrait p) -> typePointPrefere != null && p.getTypePoint() == typePointPrefere)
                            .thenComparing(p -> !autreVille || Boolean.TRUE.equals(p.getAutreVilleAutorise()))
                            .thenComparingInt(p -> p.getCapaciteMax() != null ? p.getCapaciteMax() : 0))
                    .orElse(null);

            AgenceResponse dto = agenceService.toAgenceResponse(agence, targetTime);
            scored.add(new ScoredAgency(
                    scoreTotal,
                    distanceKm,
                    totalCap,
                    opening.ouverte(),
                    opening.raison(),
                    availableCars,
                    degraded,
                    bestPoint != null ? AgenceMapper.toPointResponse(bestPoint) : null,
                    criteres,
                    dto
            ));
        }

        scored.sort(Comparator
                .comparingInt(ScoredAgency::scoreTotal).reversed()
                .thenComparing(s -> s.distanceKm() != null ? s.distanceKm() : Double.MAX_VALUE)
                .thenComparing(Comparator.comparingInt(ScoredAgency::capaciteActive).reversed()));

        List<AgenceRecommandationResponse> results = new ArrayList<>();
        int count = Math.min(limit, scored.size());
        for (int i = 0; i < count; i++) {
            ScoredAgency s = scored.get(i);
            int rang = i + 1;
            results.add(new AgenceRecommandationResponse(
                    rang,
                    s.scoreTotal(),
                    badgeFor(rang, s.scoreTotal()),
                    s.distanceKm(),
                    s.ouverte(),
                    s.raisonOuverture(),
                    s.vehiculesDisponibles(),
                    s.modeDegrade(),
                    s.pointOptimal(),
                    s.criteres(),
                    s.agence()
            ));
        }
        return results;
    }

    private String badgeFor(int rang, int score) {
        if (rang == 1 && score >= 78) return "Meilleur choix";
        if (score >= 70) return "Très recommandée";
        if (score >= 55) return "Bonne option";
        return "Alternative";
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private record ScoredAgency(
            int scoreTotal,
            Double distanceKm,
            int capaciteActive,
            boolean ouverte,
            String raisonOuverture,
            int vehiculesDisponibles,
            boolean modeDegrade,
            PointRetraitResponse pointOptimal,
            List<CritereScoreDto> criteres,
            AgenceResponse agence
    ) {
    }
}
