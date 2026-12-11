package com.driveaway.agence.service;

import com.driveaway.agence.dto.CarteReseauResponse;
import com.driveaway.agence.dto.CarteTrackingResponse;
import com.driveaway.agence.dto.CarteTrackingResponse.LiveVehiculePosition;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Simulates real-time GPS vehicle movement across active Tunisian DriveAway agency corridors
 * while staying synchronized with live fleet data from vehicule-service.
 */
@Service
public class FleetTrackingService {

    private static final int REFRESH_CATALOG_MS = 15_000;
    private static final int POLL_INTERVAL_MS = 1_500;
    private static final int MAX_TRAIL_POINTS = 10;

    private final AgenceService agenceService;
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final Map<Long, TrackedRouteState> trackedStates = new ConcurrentHashMap<>();

    private volatile CarteReseauResponse cachedCarte;
    private volatile long lastCatalogRefreshMs;

    public FleetTrackingService(AgenceService agenceService) {
        this.agenceService = agenceService;
    }

    public synchronized CarteTrackingResponse getLivePositions() {
        long nowMs = System.currentTimeMillis();
        if (cachedCarte == null || (nowMs - lastCatalogRefreshMs) > REFRESH_CATALOG_MS) {
            cachedCarte = agenceService.getCarteReseau();
            lastCatalogRefreshMs = nowMs;
        }

        List<CarteReseauResponse.AgenceMarker> activeAgences = cachedCarte.agences().stream()
                .filter(a -> "ACTIVE".equals(a.statut()))
                .toList();
        if (activeAgences.isEmpty()) {
            activeAgences = cachedCarte.agences();
        }

        List<LiveVehiculePosition> positions = new ArrayList<>();
        int movingCount = 0;

        List<CarteReseauResponse.VehiculeMarker> fleet = cachedCarte.vehicules();
        for (int i = 0; i < fleet.size(); i++) {
            CarteReseauResponse.VehiculeMarker v = fleet.get(i);
            boolean canMove = isMovableStatus(v.statut()) && activeAgences.size() >= 2;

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
                        List.of(new double[]{v.latitude(), v.longitude()})
                ));
                continue;
            }

            final int index = i;
            final List<CarteReseauResponse.AgenceMarker> pool = activeAgences;
            TrackedRouteState state = trackedStates.computeIfAbsent(
                    v.idVehicule(),
                    id -> initState(pool, index, v.statut(), nowMs)
            );

            if (running.get()) {
                advanceState(state, pool, nowMs);
                movingCount++;
            } else {
                state.lastUpdateMs = nowMs;
            }

            CarteReseauResponse.AgenceMarker from = pool.get(state.fromIdx % pool.size());
            CarteReseauResponse.AgenceMarker to = pool.get(state.toIdx % pool.size());
            double lat = round5(lerp(from.latitude(), to.latitude(), state.progress));
            double lon = round5(lerp(from.longitude(), to.longitude(), state.progress));
            int bearing = computeBearing(from.latitude(), from.longitude(), to.latitude(), to.longitude());
            int speed = running.get() ? state.speedKmh : 0;

            if (running.get()) {
                state.recordTrail(lat, lon);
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
                    lat,
                    lon,
                    speed,
                    bearing,
                    running.get(),
                    from.nom() + " → " + to.nom(),
                    from.nom(),
                    to.nom(),
                    from.ville(),
                    new ArrayList<>(state.trail)
            ));
        }

        return new CarteTrackingResponse(
                LocalDateTime.now(AgenceService.TUNIS_ZONE),
                running.get(),
                POLL_INTERVAL_MS,
                positions.size(),
                movingCount,
                cachedCarte.modeDegrade(),
                cachedCarte.sourceService(),
                positions
        );
    }

    public CarteTrackingResponse setTrackingRunning(boolean active) {
        this.running.set(active);
        return getLivePositions();
    }

    private boolean isMovableStatus(String statut) {
        return "DISPONIBLE".equalsIgnoreCase(statut) || "LOUE".equalsIgnoreCase(statut);
    }

    private TrackedRouteState initState(List<CarteReseauResponse.AgenceMarker> pool,
                                        int index,
                                        String statut,
                                        long nowMs) {
        int size = pool.size();
        int fromIdx = index % size;
        int step = (index % 3) + 1;
        int toIdx = (fromIdx + step) % size;
        if (toIdx == fromIdx) {
            toIdx = (fromIdx + 1) % size;
        }
        int speedKmh = "LOUE".equalsIgnoreCase(statut) ? 72 + (index * 7) % 28 : 42 + (index * 5) % 18;
        // Distinct phase offset so cars start visibly spread along corridors
        double initialProgress = ((index * 0.23) % 0.85);
        TrackedRouteState state = new TrackedRouteState(fromIdx, toIdx, initialProgress, speedKmh, nowMs);

        CarteReseauResponse.AgenceMarker from = pool.get(fromIdx);
        CarteReseauResponse.AgenceMarker to = pool.get(toIdx);
        state.recordTrail(
                round5(lerp(from.latitude(), to.latitude(), initialProgress)),
                round5(lerp(from.longitude(), to.longitude(), initialProgress))
        );
        return state;
    }

    private void advanceState(TrackedRouteState state,
                              List<CarteReseauResponse.AgenceMarker> pool,
                              long nowMs) {
        double dtSec = Math.min(5.0, Math.max(0.1, (nowMs - state.lastUpdateMs) / 1000.0));
        state.lastUpdateMs = nowMs;

        // Advance progress cleanly (~18s per inter-agency demo leg for smooth live visual tracking)
        double progressDelta = (state.speedKmh / 1400.0) * dtSec;
        state.progress += progressDelta;

        if (state.progress >= 1.0) {
            state.progress = state.progress % 1.0;
            int prevFrom = state.fromIdx;
            state.fromIdx = state.toIdx % pool.size();
            int nextTo = (state.fromIdx + 1 + (prevFrom % 2)) % pool.size();
            if (nextTo == state.fromIdx) {
                nextTo = (state.fromIdx + 1) % pool.size();
            }
            state.toIdx = nextTo;
        }
    }

    private double lerp(double start, double end, double t) {
        return start + (end - start) * t;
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

    private static final class TrackedRouteState {
        int fromIdx;
        int toIdx;
        double progress;
        final int speedKmh;
        long lastUpdateMs;
        final Deque<double[]> trail = new ArrayDeque<>();

        TrackedRouteState(int fromIdx, int toIdx, double progress, int speedKmh, long lastUpdateMs) {
            this.fromIdx = fromIdx;
            this.toIdx = toIdx;
            this.progress = progress;
            this.speedKmh = speedKmh;
            this.lastUpdateMs = lastUpdateMs;
        }

        void recordTrail(double lat, double lon) {
            double[] last = trail.peekLast();
            if (last == null || Math.abs(last[0] - lat) > 0.0005 || Math.abs(last[1] - lon) > 0.0005) {
                trail.addLast(new double[]{lat, lon});
                while (trail.size() > MAX_TRAIL_POINTS) {
                    trail.removeFirst();
                }
            }
        }
    }
}
