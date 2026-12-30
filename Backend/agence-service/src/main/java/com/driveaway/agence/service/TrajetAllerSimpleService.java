package com.driveaway.agence.service;

import com.driveaway.agence.dto.PointRetraitResponse;
import com.driveaway.agence.dto.TrajetAllerSimpleResponse;
import com.driveaway.agence.mapper.AgenceMapper;
import com.driveaway.agence.model.Agence;
import com.driveaway.agence.model.PointRetrait;
import com.driveaway.agence.model.StatutAgence;
import com.driveaway.agence.repository.PointRetraitRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Calcule un trajet aller-simple entre deux agences DriveAway :
 * - vérifie l'éligibilité opérationnelle et les points optimaux de départ / retour,
 * - calcule l'itinéraire routier réel via OSRM (gratuit) avec cache et fallback Haversine,
 * - calcule les frais transparents de rapatriement aller-simple en dinars tunisiens (DT).
 */
@Service
public class TrajetAllerSimpleService {

    private static final Logger log = LoggerFactory.getLogger(TrajetAllerSimpleService.class);
    private static final double ROAD_DETOUR_FACTOR = 1.24;
    private static final double AVG_SPEED_KMH = 72.0;
    private static final double BASE_FEE_DT = 30.0;
    private static final double PER_KM_FEE_DT = 0.45;
    private static final double MAX_FEE_DT = 240.0;
    private static final int MAX_TRACE_POINTS = 80;

    private final AgenceService agenceService;
    private final PointRetraitRepository pointRetraitRepository;
    private final String osrmBaseUrl;
    private final RestClient osrmClient;
    private final Map<String, RouteComputation> routeCache = new ConcurrentHashMap<>();

    public TrajetAllerSimpleService(AgenceService agenceService,
                                    PointRetraitRepository pointRetraitRepository,
                                    @Value("${app.tracking.osrm-url:}") String osrmBaseUrl) {
        this.agenceService = agenceService;
        this.pointRetraitRepository = pointRetraitRepository;
        this.osrmBaseUrl = osrmBaseUrl != null ? osrmBaseUrl.trim().replaceAll("/+$", "") : "";

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2500);
        factory.setReadTimeout(3500);
        this.osrmClient = RestClient.builder()
                .requestFactory(factory)
                .defaultHeader("User-Agent", "DriveAway-AgenceService/1.0")
                .build();
    }

    @Transactional(readOnly = true)
    public TrajetAllerSimpleResponse calculerTrajet(Long departId, Long retourId) {
        Agence depart = agenceService.getAgenceOrThrow(departId);
        Agence retour = agenceService.getAgenceOrThrow(retourId);
        boolean memeAgence = depart.getId().equals(retour.getId());

        List<PointRetrait> pointsDepart = pointRetraitRepository.findByAgenceIdOrderByIdAsc(depart.getId());
        List<PointRetrait> pointsRetour = memeAgence
                ? pointsDepart
                : pointRetraitRepository.findByAgenceIdOrderByIdAsc(retour.getId());

        PointRetrait optimalDepart = pointsDepart.stream()
                .filter(p -> Boolean.TRUE.equals(p.getActif()) && Boolean.TRUE.equals(p.getRetraitAutorise()))
                .max(Comparator.comparingInt(p -> p.getCapaciteMax() != null ? p.getCapaciteMax() : 0))
                .orElse(null);

        PointRetrait optimalRetour = pointsRetour.stream()
                .filter(p -> Boolean.TRUE.equals(p.getActif()) && Boolean.TRUE.equals(p.getRetourAutorise()))
                .filter(p -> memeAgence || Boolean.TRUE.equals(p.getAutreVilleAutorise()))
                .max(Comparator.comparingInt(p -> p.getCapaciteMax() != null ? p.getCapaciteMax() : 0))
                .orElse(null);

        boolean autorise;
        String raison;
        if (depart.getStatut() != StatutAgence.ACTIVE) {
            autorise = false;
            raison = "Départ impossible : l'agence '" + depart.getNom() + "' est " + formatStatut(depart.getStatut()) + ".";
        } else if (retour.getStatut() != StatutAgence.ACTIVE) {
            autorise = false;
            raison = "Retour impossible : l'agence '" + retour.getNom() + "' est " + formatStatut(retour.getStatut()) + ".";
        } else if (optimalDepart == null) {
            autorise = false;
            raison = "Aucun point de retrait actif n'est disponible dans l'agence de départ.";
        } else if (optimalRetour == null) {
            autorise = false;
            raison = memeAgence
                    ? "Aucun point actif n'accepte la restitution dans cette agence."
                    : "Retour aller-simple non autorisé sur '" + retour.getNom() + "' (aucun point inter-villes actif).";
        } else if (memeAgence) {
            autorise = true;
            raison = "Retour dans la même agence : aucuns frais aller-simple (0 DT).";
        } else {
            autorise = true;
            raison = "Trajet aller-simple autorisé entre '" + depart.getNom() + "' et '" + retour.getNom() + "'.";
        }

        PointRetraitResponse departDto = optimalDepart != null ? AgenceMapper.toPointResponse(optimalDepart) : null;
        PointRetraitResponse retourDto = optimalRetour != null ? AgenceMapper.toPointResponse(optimalRetour) : null;

        if (memeAgence) {
            List<double[]> singlePoint = (depart.getLatitude() != null && depart.getLongitude() != null)
                    ? List.of(new double[]{depart.getLatitude(), depart.getLongitude()})
                    : List.of();
            return new TrajetAllerSimpleResponse(
                    depart.getId(), depart.getNom(), depart.getVille(),
                    retour.getId(), retour.getNom(), retour.getVille(),
                    true, autorise, raison,
                    0.0, 0, "MEME_AGENCE", 0.0,
                    departDto, retourDto, singlePoint
            );
        }

        Double lat1 = optimalDepart != null && optimalDepart.getLatitude() != null
                ? optimalDepart.getLatitude() : depart.getLatitude();
        Double lon1 = optimalDepart != null && optimalDepart.getLongitude() != null
                ? optimalDepart.getLongitude() : depart.getLongitude();
        Double lat2 = optimalRetour != null && optimalRetour.getLatitude() != null
                ? optimalRetour.getLatitude() : retour.getLatitude();
        Double lon2 = optimalRetour != null && optimalRetour.getLongitude() != null
                ? optimalRetour.getLongitude() : retour.getLongitude();

        RouteComputation route = (lat1 != null && lon1 != null && lat2 != null && lon2 != null)
                ? computeRoute(depart.getId() + "->" + retour.getId(), lat1, lon1, lat2, lon2)
                : new RouteComputation(0.0, 0, "NON_GEOLOCALISE", List.of());

        double fraisDt = autorise
                ? round2(Math.min(MAX_FEE_DT, BASE_FEE_DT + route.distanceKm() * PER_KM_FEE_DT))
                : 0.0;

        return new TrajetAllerSimpleResponse(
                depart.getId(), depart.getNom(), depart.getVille(),
                retour.getId(), retour.getNom(), retour.getVille(),
                false, autorise, raison,
                route.distanceKm(), route.dureeMinutes(), route.modeCalcul(), fraisDt,
                departDto, retourDto, route.trace()
        );
    }

    private RouteComputation computeRoute(String key, double lat1, double lon1, double lat2, double lon2) {
        RouteComputation cached = routeCache.get(key);
        if (cached != null) {
            return cached;
        }

        RouteComputation result = tryOsrmRoute(lat1, lon1, lat2, lon2);
        if (result == null) {
            double airKm = agenceService.computeHaversineKm(lat1, lon1, lat2, lon2);
            double roadKm = round1(airKm * ROAD_DETOUR_FACTOR);
            int minutes = Math.max(5, (int) Math.round((roadKm / AVG_SPEED_KMH) * 60.0));
            List<double[]> trace = List.of(new double[]{lat1, lon1}, new double[]{lat2, lon2});
            result = new RouteComputation(roadKm, minutes, "HAVERSINE", trace);
        }

        routeCache.put(key, result);
        return result;
    }

    private RouteComputation tryOsrmRoute(double lat1, double lon1, double lat2, double lon2) {
        if (osrmBaseUrl.isEmpty()) {
            return null;
        }
        String url = String.format(
                Locale.ROOT,
                "%s/route/v1/driving/%.5f,%.5f;%.5f,%.5f?overview=full&geometries=geojson",
                osrmBaseUrl, lon1, lat1, lon2, lat2
        );
        try {
            JsonNode root = osrmClient.get().uri(url).retrieve().body(JsonNode.class);
            JsonNode routes = root != null ? root.path("routes") : null;
            if (routes == null || !routes.isArray() || routes.isEmpty()) {
                return null;
            }
            JsonNode first = routes.get(0);
            double distanceKm = round1(first.path("distance").asDouble(0.0) / 1000.0);
            int durationMin = Math.max(1, (int) Math.round(first.path("duration").asDouble(0.0) / 60.0));
            JsonNode coords = first.path("geometry").path("coordinates");

            List<double[]> raw = new ArrayList<>();
            if (coords.isArray()) {
                for (JsonNode pt : coords) {
                    if (pt.isArray() && pt.size() >= 2) {
                        raw.add(new double[]{pt.get(1).asDouble(), pt.get(0).asDouble()});
                    }
                }
            }
            List<double[]> trace = downsample(raw, MAX_TRACE_POINTS);
            if (distanceKm <= 0.0 || trace.size() < 2) {
                return null;
            }
            return new RouteComputation(distanceKm, durationMin, "OSRM", trace);
        } catch (Exception ex) {
            log.debug("OSRM indisponible pour le trajet aller-simple, fallback Haversine : {}", ex.getMessage());
            return null;
        }
    }

    private List<double[]> downsample(List<double[]> points, int maxCount) {
        if (points.size() <= maxCount) {
            return points;
        }
        List<double[]> sampled = new ArrayList<>(maxCount);
        double step = (double) (points.size() - 1) / (maxCount - 1);
        for (int i = 0; i < maxCount; i++) {
            int idx = (int) Math.round(i * step);
            sampled.add(points.get(Math.min(idx, points.size() - 1)));
        }
        return sampled;
    }

    private String formatStatut(StatutAgence statut) {
        return statut == StatutAgence.FERMEE_TEMPORAIREMENT
                ? "fermée temporairement"
                : "fermée définitivement";
    }

    private double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private record RouteComputation(double distanceKm, int dureeMinutes, String modeCalcul, List<double[]> trace) {
    }
}
