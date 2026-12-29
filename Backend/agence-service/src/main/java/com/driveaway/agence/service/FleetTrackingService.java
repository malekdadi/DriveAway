package com.driveaway.agence.service;

import com.driveaway.agence.dto.CarteReseauResponse;
import com.driveaway.agence.dto.CarteTrackingResponse;
import com.driveaway.agence.dto.CarteTrackingResponse.LiveVehiculePosition;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Real-time GPS tracker driving vehicles randomly along real OpenStreetMap roads (via OSRM)
 * between active DriveAway agencies and pickup points at realistic speeds.
 */
@Service
public class FleetTrackingService {

    private static final Logger log = LoggerFactory.getLogger(FleetTrackingService.class);
    private static final int REFRESH_CATALOG_MS = 15_000;
    private static final int POLL_INTERVAL_MS = 1_000;
    private static final int MAX_TRAIL_POINTS = 35;

    private final AgenceService agenceService;
    private final String osrmBaseUrl;
    private final RestClient osrmClient;
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final AtomicInteger speedMultiplier = new AtomicInteger(2);
    private final AtomicBoolean demoWhenOffline = new AtomicBoolean(false);
    private final Map<Long, TrackedVehicleState> trackedStates = new ConcurrentHashMap<>();
    private final Map<String, StreetRoute> routeCache = new ConcurrentHashMap<>();

    private volatile CarteReseauResponse cachedCarte;
    private volatile long lastCatalogRefreshMs;

    public FleetTrackingService(AgenceService agenceService,
                                @Value("${app.tracking.osrm-url:}") String osrmBaseUrl) {
        this.agenceService = agenceService;
        this.osrmBaseUrl = osrmBaseUrl != null ? osrmBaseUrl.trim().replaceAll("/+$", "") : "";

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2500);
        factory.setReadTimeout(3500);
        this.osrmClient = RestClient.builder()
                .requestFactory(factory)
                .defaultHeader("User-Agent", "DriveAway-AgenceService/1.0")
                .build();
    }

    public synchronized CarteTrackingResponse getLivePositions() {
        return getLivePositions(null);
    }

    public synchronized CarteTrackingResponse getLivePositions(Boolean demoOverride) {
        long nowMs = System.currentTimeMillis();
        if (cachedCarte == null || (nowMs - lastCatalogRefreshMs) > REFRESH_CATALOG_MS) {
            cachedCarte = agenceService.getCarteReseau();
            lastCatalogRefreshMs = nowMs;
        }

        List<StreetHub> streetHubs = buildStreetHubs(cachedCarte);
        List<LiveVehiculePosition> positions = new ArrayList<>();
        int movingCount = 0;

        boolean useDemo = Boolean.TRUE.equals(demoOverride) || demoWhenOffline.get();
        List<CarteReseauResponse.VehiculeMarker> fleet = cachedCarte.vehicules();
        String sourceService = cachedCarte.sourceService();
        if (!fleet.isEmpty()) {
            trackedStates.keySet().removeIf(id -> id >= 9000L);
        } else if (useDemo && !streetHubs.isEmpty()) {
            fleet = buildDemoFleet(streetHubs);
            sourceService = "demo-hors-ligne (vehicule-service injoignable)";
        }

        for (int i = 0; i < fleet.size(); i++) {
            CarteReseauResponse.VehiculeMarker v = fleet.get(i);
            boolean canMove = isMovableStatus(v.statut()) && streetHubs.size() >= 2;

            if (!canMove) {
                positions.add(new LiveVehiculePosition(
                        v.idVehicule(),
                        v.immatriculation(),
                        v.marque(),
                        v.modele(),
                        v.annee(),
                        v.kilometrage(),
                        v.statut(),
                        v.categorieNom(),
                        v.imageUrl(),
                        v.latitude(),
                        v.longitude(),
                        0,
                        0,
                        false,
                        "Stationné — " + v.agenceNom(),
                        v.agenceNom(),
                        v.agenceNom(),
                        v.agenceVille(),
                        "static",
                        List.of(new double[]{v.latitude(), v.longitude()})
                ));
                continue;
            }

            final int index = i;
            TrackedVehicleState state = trackedStates.computeIfAbsent(
                    v.idVehicule(),
                    id -> initState(streetHubs, index, v.statut(), nowMs)
            );

            if (running.get()) {
                advanceAlongStreet(state, streetHubs, nowMs);
                movingCount++;
            } else {
                state.lastUpdateMs = nowMs;
            }

            SampledPosition sample = sampleRoute(state.route, state.distanceMeters);
            int speed = running.get() ? state.speedKmh : 0;
            if (running.get()) {
                state.recordTrail(sample.lat(), sample.lon());
            }

            positions.add(new LiveVehiculePosition(
                    v.idVehicule(),
                    v.immatriculation(),
                    v.marque(),
                    v.modele(),
                    v.annee(),
                    v.kilometrage(),
                    v.statut(),
                    v.categorieNom(),
                    v.imageUrl(),
                    sample.lat(),
                    sample.lon(),
                    speed,
                    sample.bearing(),
                    running.get(),
                    state.from.label() + " → " + state.to.label(),
                    state.from.label(),
                    state.to.label(),
                    state.from.ville(),
                    state.route.mode(),
                    new ArrayList<>(state.trail)
            ));
        }

        return new CarteTrackingResponse(
                LocalDateTime.now(AgenceService.TUNIS_ZONE),
                running.get(),
                speedMultiplier.get(),
                demoWhenOffline.get(),
                POLL_INTERVAL_MS,
                positions.size(),
                movingCount,
                cachedCarte.modeDegrade(),
                sourceService,
                positions
        );
    }

    public CarteTrackingResponse updateTrackingSettings(Boolean active, Integer newSpeedMultiplier) {
        return updateTrackingSettings(active, newSpeedMultiplier, null);
    }

    public CarteTrackingResponse updateTrackingSettings(Boolean active,
                                                        Integer newSpeedMultiplier,
                                                        Boolean demoOffline) {
        if (active != null) {
            this.running.set(active);
        }
        if (newSpeedMultiplier != null) {
            int clamped = Math.max(1, Math.min(10, newSpeedMultiplier));
            this.speedMultiplier.set(clamped);
        }
        if (demoOffline != null) {
            this.demoWhenOffline.set(demoOffline);
        }
        return getLivePositions();
    }

    private List<CarteReseauResponse.VehiculeMarker> buildDemoFleet(List<StreetHub> hubs) {
        record DemoSpec(long id, String plate, String marque, String modele, int year, int km, String statut, String cat) {}
        List<DemoSpec> specs = List.of(
                new DemoSpec(9001L, "198 TUN 4201", "Renault", "Clio 5", 2024, 18400, "DISPONIBLE", "Citadine"),
                new DemoSpec(9002L, "215 TUN 8810", "Peugeot", "3008 GT", 2024, 14200, "LOUE", "SUV"),
                new DemoSpec(9003L, "209 TUN 3340", "Volkswagen", "Golf 8", 2023, 29100, "DISPONIBLE", "Compacte"),
                new DemoSpec(9004L, "224 TUN 9902", "Mercedes", "Classe E", 2024, 9500, "LOUE", "Berline Premium"),
                new DemoSpec(9005L, "195 TUN 1120", "BMW", "X5", 2022, 47800, "EN_MAINTENANCE", "SUV Luxe"),
                new DemoSpec(9006L, "231 TUN 7745", "Range Rover", "Sport", 2025, 5100, "DISPONIBLE", "SUV Luxe")
        );
        List<CarteReseauResponse.VehiculeMarker> list = new ArrayList<>(specs.size());
        for (int i = 0; i < specs.size(); i++) {
            DemoSpec s = specs.get(i);
            StreetHub hub = hubs.get(i % hubs.size());
            list.add(new CarteReseauResponse.VehiculeMarker(
                    s.id(), s.plate(), s.marque(), s.modele(), s.year(), s.km(),
                    s.statut(), s.cat(), null, 0L, hub.label(), hub.ville(), hub.label(),
                    hub.lat(), hub.lon()
            ));
        }
        return list;
    }

    private boolean isMovableStatus(String statut) {
        return "DISPONIBLE".equalsIgnoreCase(statut) || "LOUE".equalsIgnoreCase(statut);
    }

    private List<StreetHub> buildStreetHubs(CarteReseauResponse carte) {
        List<StreetHub> hubs = new ArrayList<>();
        for (CarteReseauResponse.AgenceMarker a : carte.agences()) {
            if ("ACTIVE".equals(a.statut())) {
                hubs.add(new StreetHub(a.nom(), a.ville(), a.latitude(), a.longitude()));
            }
        }
        for (CarteReseauResponse.PointMarker p : carte.pointsRetrait()) {
            if (p.actif()) {
                hubs.add(new StreetHub(p.nom(), p.agenceVille(), p.latitude(), p.longitude()));
            }
        }
        return hubs;
    }

    private TrackedVehicleState initState(List<StreetHub> hubs, int index, String statut, long nowMs) {
        StreetHub start = hubs.get((index * 3) % hubs.size());
        StreetHub dest = pickRandomDestination(hubs, start);
        StreetRoute route = resolveStreetRoute(start, dest);

        int speedKmh = "LOUE".equalsIgnoreCase(statut)
                ? 48 + ThreadLocalRandom.current().nextInt(26)
                : 34 + ThreadLocalRandom.current().nextInt(20);

        double startDistance = route.totalMeters() * ((index * 0.19) % 0.75);
        TrackedVehicleState state = new TrackedVehicleState(start, dest, route, startDistance, speedKmh, nowMs);
        SampledPosition initial = sampleRoute(route, startDistance);
        state.recordTrail(initial.lat(), initial.lon());
        return state;
    }

    private void advanceAlongStreet(TrackedVehicleState state, List<StreetHub> hubs, long nowMs) {
        double dtSec = Math.min(3.0, Math.max(0.05, (nowMs - state.lastUpdateMs) / 1000.0));
        state.lastUpdateMs = nowMs;

        // Real speed in m/s * visual speedMultiplier (e.g. 45 km/h = 12.5 m/s * 2x = 25 m/s)
        double metersPerSec = (state.speedKmh / 3.6) * speedMultiplier.get();
        state.distanceMeters += metersPerSec * dtSec;

        if (state.distanceMeters >= state.route.totalMeters()) {
            StreetHub newStart = state.to;
            StreetHub newDest = pickRandomDestination(hubs, newStart);
            state.from = newStart;
            state.to = newDest;
            state.route = resolveStreetRoute(newStart, newDest);
            state.distanceMeters = 0.0;
            state.speedKmh = ThreadLocalRandom.current().nextInt(36, 72);
            state.trail.clear();
        }
    }

    private StreetHub pickRandomDestination(List<StreetHub> hubs, StreetHub origin) {
        // Prefer realistic city & regional street trips (1 km to 65 km)
        List<StreetHub> regional = hubs.stream()
                .filter(h -> {
                    double km = haversineMeters(origin.lat(), origin.lon(), h.lat(), h.lon()) / 1000.0;
                    return km >= 1.2 && km <= 65.0;
                })
                .toList();

        if (!regional.isEmpty()) {
            return regional.get(ThreadLocalRandom.current().nextInt(regional.size()));
        }

        List<StreetHub> anyFar = hubs.stream()
                .filter(h -> haversineMeters(origin.lat(), origin.lon(), h.lat(), h.lon()) >= 800.0)
                .toList();
        if (!anyFar.isEmpty()) {
            return anyFar.get(ThreadLocalRandom.current().nextInt(anyFar.size()));
        }
        return hubs.get(ThreadLocalRandom.current().nextInt(hubs.size()));
    }

    private StreetRoute resolveStreetRoute(StreetHub from, StreetHub to) {
        String key = String.format(Locale.ROOT, "%.4f,%.4f->%.4f,%.4f",
                from.lat(), from.lon(), to.lat(), to.lon());
        StreetRoute cached = routeCache.get(key);
        if (cached != null) {
            return cached;
        }

        StreetRoute resolved = null;
        if (!osrmBaseUrl.isEmpty()) {
            resolved = fetchOsrmRoute(from, to);
        }
        if (resolved == null) {
            resolved = buildFallbackRoute(from, to);
        }
        routeCache.put(key, resolved);
        return resolved;
    }

    private StreetRoute fetchOsrmRoute(StreetHub from, StreetHub to) {
        String url = String.format(Locale.ROOT, "%s/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson",
                osrmBaseUrl, from.lon(), from.lat(), to.lon(), to.lat());
        try {
            JsonNode root = osrmClient.get().uri(url).retrieve().body(JsonNode.class);
            if (root == null || !"Ok".equalsIgnoreCase(root.path("code").asText())) {
                return null;
            }
            JsonNode coords = root.path("routes").path(0).path("geometry").path("coordinates");
            if (!coords.isArray() || coords.size() < 2) {
                return null;
            }
            List<double[]> points = new ArrayList<>(coords.size());
            for (JsonNode pt : coords) {
                double lon = pt.get(0).asDouble();
                double lat = pt.get(1).asDouble();
                points.add(new double[]{lat, lon});
            }
            return createRouteFromPoints(points, "OSRM-streets");
        } catch (Exception ex) {
            log.warn("OSRM indisponible ({}), fallback route utilise : {}", url, ex.getMessage());
            return null;
        }
    }

    private StreetRoute buildFallbackRoute(StreetHub from, StreetHub to) {
        int steps = 12;
        List<double[]> points = new ArrayList<>(steps + 1);
        for (int s = 0; s <= steps; s++) {
            double t = (double) s / steps;
            points.add(new double[]{
                    from.lat() + (to.lat() - from.lat()) * t,
                    from.lon() + (to.lon() - from.lon()) * t
            });
        }
        return createRouteFromPoints(points, "fallback-line");
    }

    private StreetRoute createRouteFromPoints(List<double[]> points, String mode) {
        double[] cumulative = new double[points.size()];
        cumulative[0] = 0.0;
        for (int i = 1; i < points.size(); i++) {
            double[] a = points.get(i - 1);
            double[] b = points.get(i);
            cumulative[i] = cumulative[i - 1] + haversineMeters(a[0], a[1], b[0], b[1]);
        }
        double total = Math.max(1.0, cumulative[points.size() - 1]);
        return new StreetRoute(points, cumulative, total, mode);
    }

    private SampledPosition sampleRoute(StreetRoute route, double distMeters) {
        double clamped = Math.max(0.0, Math.min(route.totalMeters(), distMeters));
        double[] cum = route.cumulativeMeters();
        int idx = Arrays.binarySearch(cum, clamped);
        int segIdx;
        if (idx >= 0) {
            segIdx = Math.min(idx, route.points().size() - 2);
        } else {
            segIdx = Math.max(0, Math.min((-idx - 2), route.points().size() - 2));
        }

        double segStart = cum[segIdx];
        double segEnd = cum[segIdx + 1];
        double segLen = Math.max(0.1, segEnd - segStart);
        double t = Math.max(0.0, Math.min(1.0, (clamped - segStart) / segLen));

        double[] p1 = route.points().get(segIdx);
        double[] p2 = route.points().get(segIdx + 1);
        double lat = round5(p1[0] + (p2[0] - p1[0]) * t);
        double lon = round5(p1[1] + (p2[1] - p1[1]) * t);
        int bearing = computeBearing(p1[0], p1[1], p2[0], p2[1]);
        return new SampledPosition(lat, lon, bearing);
    }

    private double haversineMeters(double lat1, double lon1, double lat2, double lon2) {
        double r = 6_371_000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2.0 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1.0 - a));
    }

    private double round5(double value) {
        return Math.round(value * 100000.0) / 100000.0;
    }

    private int computeBearing(double lat1Deg, double lon1Deg, double lat2Deg, double lon2Deg) {
        double lat1 = Math.toRadians(lat1Deg);
        double lat2 = Math.toRadians(lat2Deg);
        double dLon = Math.toRadians(lon2Deg - lon1Deg);
        double y = Math.sin(dLon) * Math.cos(lat2);
        double x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
        double bearing = Math.toDegrees(Math.atan2(y, x));
        return (int) Math.round((bearing + 360.0) % 360.0);
    }

    private record StreetHub(String label, String ville, double lat, double lon) {
    }

    private record StreetRoute(List<double[]> points, double[] cumulativeMeters, double totalMeters, String mode) {
    }

    private record SampledPosition(double lat, double lon, int bearing) {
    }

    private static final class TrackedVehicleState {
        StreetHub from;
        StreetHub to;
        StreetRoute route;
        double distanceMeters;
        int speedKmh;
        long lastUpdateMs;
        final Deque<double[]> trail = new ArrayDeque<>();

        TrackedVehicleState(StreetHub from,
                            StreetHub to,
                            StreetRoute route,
                            double distanceMeters,
                            int speedKmh,
                            long lastUpdateMs) {
            this.from = from;
            this.to = to;
            this.route = route;
            this.distanceMeters = distanceMeters;
            this.speedKmh = speedKmh;
            this.lastUpdateMs = lastUpdateMs;
        }

        void recordTrail(double lat, double lon) {
            double[] last = trail.peekLast();
            if (last == null || Math.abs(last[0] - lat) > 0.00015 || Math.abs(last[1] - lon) > 0.00015) {
                trail.addLast(new double[]{lat, lon});
                while (trail.size() > MAX_TRAIL_POINTS) {
                    trail.removeFirst();
                }
            }
        }
    }
}
