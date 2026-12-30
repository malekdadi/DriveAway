package com.driveaway.reservation.service;

import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.config.GeminiProperties;
import com.driveaway.reservation.dto.recommandation.RecommandationRequest;
import com.driveaway.reservation.dto.recommandation.RecommandationTopResponse;
import com.driveaway.reservation.dto.recommandation.RecommandationVehiculeResponse;
import com.driveaway.reservation.ia.GeminiClient;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.repository.ReservationRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Recommande les 3 meilleurs véhicules pour un client authentifié en analysant
 * son historique de réservations et ses choix récents via Google Gemini (API Interactions),
 * avec cache court (économie du quota gratuit) et repli déterministe si l'IA est indisponible.
 */
@Service
public class RecommandationService {

    private static final Logger log = LoggerFactory.getLogger(RecommandationService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_RECOMMENDATIONS = 3;
    private static final long CACHE_TTL_SECONDS = 90;

    private record CacheEntry(Instant expiresAt, RecommandationTopResponse value) {}

    private final ReservationRepository reservationRepository;
    private final VehiculeClient vehiculeClient;
    private final TarifService tarifService;
    private final GeminiProperties geminiProperties;
    private final GeminiClient geminiClient;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    public RecommandationService(ReservationRepository reservationRepository,
                                 VehiculeClient vehiculeClient,
                                 TarifService tarifService,
                                 GeminiProperties geminiProperties,
                                 GeminiClient geminiClient) {
        this.reservationRepository = reservationRepository;
        this.vehiculeClient = vehiculeClient;
        this.tarifService = tarifService;
        this.geminiProperties = geminiProperties;
        this.geminiClient = geminiClient;
    }

    public RecommandationTopResponse recommanderTop3(RecommandationRequest request) {
        RecommandationRequest req = request == null
                ? new RecommandationRequest(null, List.of(), List.of(), List.of(), List.of(), null)
                : request;

        List<VehiculeDto> flotte = chargerFlotte();
        if (flotte.isEmpty()) {
            return new RecommandationTopResponse("aucun-vehicule", false, 0,
                    "Aucun véhicule disponible dans le catalogue pour le moment.", List.of());
        }

        Map<Long, BigDecimal> tarifsOfficiels = chargerTarifs();
        Map<Long, VehiculeDto> parId = flotte.stream()
                .filter(v -> v.idVehicule() != null)
                .collect(Collectors.toMap(VehiculeDto::idVehicule, v -> v, (a, b) -> a, LinkedHashMap::new));

        List<Reservation> historique = req.clientId() != null
                ? reservationRepository.findByClientIdOrderByDateReservationDesc(req.clientId())
                : List.of();

        List<VehiculeDto> candidats = selectionnerCandidats(flotte);
        ProfilClient profil = construireProfil(historique, parId, req);

        String cacheKey = buildCacheKey(req, historique.size(), candidats);
        CacheEntry cached = cache.get(cacheKey);
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            return cached.value();
        }

        if (geminiProperties.cle() != null && !geminiProperties.cle().isBlank()) {
            try {
                RecommandationTopResponse ia = appelerGemini(candidats, tarifsOfficiels, historique, parId, req, profil);
                if (ia != null && !ia.top3().isEmpty()) {
                    cache.put(cacheKey, new CacheEntry(Instant.now().plusSeconds(CACHE_TTL_SECONDS), ia));
                    return ia;
                }
            } catch (Exception e) {
                log.warn("Recommandation Gemini indisponible, repli algorithmique activé : {}", e.getMessage());
            }
        }

        return repliDeterministe(candidats, tarifsOfficiels, historique.size(), profil, req);
    }

    private String buildCacheKey(RecommandationRequest req, int histCount, List<VehiculeDto> candidats) {
        return String.join("|",
                String.valueOf(req.clientId()),
                String.valueOf(histCount),
                String.valueOf(candidats.size()),
                String.join(",", req.categoriesPrefereesOrEmpty()),
                String.join(",", req.marquesPrefereesOrEmpty()),
                String.join(",", req.recherchesOrEmpty()),
                req.vehiculesConsultesOrEmpty().stream().map(String::valueOf).collect(Collectors.joining(",")),
                String.valueOf(req.budgetMax()));
    }

    private List<VehiculeDto> chargerFlotte() {
        try {
            List<VehiculeDto> liste = vehiculeClient.listerVehicules();
            return liste == null ? List.of() : liste;
        } catch (Exception e) {
            log.warn("vehicule-service indisponible pour les recommandations : {}", e.getMessage());
            return List.of();
        }
    }

    private Map<Long, BigDecimal> chargerTarifs() {
        try {
            return tarifService.catalogue();
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static List<VehiculeDto> selectionnerCandidats(List<VehiculeDto> flotte) {
        List<VehiculeDto> disponibles = flotte.stream()
                .filter(v -> v.idVehicule() != null && VehiculeClient.STATUT_DISPONIBLE.equalsIgnoreCase(v.statut()))
                .toList();
        if (disponibles.size() >= MAX_RECOMMENDATIONS) {
            return disponibles;
        }
        List<VehiculeDto> actifs = new ArrayList<>(disponibles);
        for (VehiculeDto v : flotte) {
            if (v.idVehicule() != null && !"HORS_SERVICE".equalsIgnoreCase(v.statut()) && !actifs.contains(v)) {
                actifs.add(v);
            }
        }
        return actifs.isEmpty() ? flotte : actifs;
    }

    private RecommandationTopResponse appelerGemini(List<VehiculeDto> candidats,
                                                    Map<Long, BigDecimal> tarifs,
                                                    List<Reservation> historique,
                                                    Map<Long, VehiculeDto> parId,
                                                    RecommandationRequest req,
                                                    ProfilClient profil) throws Exception {
        String modele = geminiProperties.modele() == null || geminiProperties.modele().isBlank()
                ? "gemini-3.5-flash-lite"
                : geminiProperties.modele().trim();

        Map<String, Object> promptData = new LinkedHashMap<>();
        promptData.put("historiqueReservations", historique.stream().limit(15).map(r -> {
            VehiculeDto v = parId.get(r.getVehiculeId());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("vehiculeId", r.getVehiculeId());
            m.put("marque", v != null ? v.marque() : "Inconnue");
            m.put("modele", v != null ? v.modele() : "Inconnu");
            m.put("categorie", v != null ? v.nomCategorie() : "Inconnue");
            m.put("statut", r.getStatut().name());
            m.put("dateDebut", r.getDateDebut().toString());
            return m;
        }).toList());
        promptData.put("choixRecents", Map.of(
                "categoriesPreferees", req.categoriesPrefereesOrEmpty(),
                "marquesPreferees", req.marquesPrefereesOrEmpty(),
                "recherches", req.recherchesOrEmpty(),
                "vehiculesConsultes", req.vehiculesConsultesOrEmpty(),
                "budgetMax", req.budgetMax() == null ? "aucun" : req.budgetMax()
        ));
        promptData.put("candidats", candidats.stream().limit(25).map(v -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("idVehicule", v.idVehicule());
            m.put("marque", v.marque());
            m.put("modele", v.modele());
            m.put("categorie", v.nomCategorie());
            m.put("annee", v.annee());
            m.put("kilometrage", v.kilometrage());
            m.put("prixJournalier", prixEffectif(v, tarifs));
            m.put("statut", v.statut());
            return m;
        }).toList());

        String consigne = "Tu es l'assistant de recommandation DriveAway. Analyse l'historique de réservations et les choix récents "
                + "du client pour classer les 3 meilleurs véhicules parmi les candidats. Réponds uniquement en JSON valide.";

        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "resumeProfil", Map.of("type", "string"),
                        "recommandations", Map.of(
                                "type", "array",
                                "items", Map.of(
                                        "type", "object",
                                        "properties", Map.of(
                                                "idVehicule", Map.of("type", "integer"),
                                                "score", Map.of("type", "integer"),
                                                "raison", Map.of("type", "string")
                                        ),
                                        "required", List.of("idVehicule", "score", "raison")
                                )
                        )
                ),
                "required", List.of("resumeProfil", "recommandations")
        );

        String reponseTexte = geminiClient.demander(
                consigne,
                JSON.writeValueAsString(promptData),
                List.of(),
                schema,
                650
        );

        JsonNode parsed = JSON.readTree(nettoyerJson(reponseTexte));
        Map<Long, VehiculeDto> candidatParId = candidats.stream()
                .collect(Collectors.toMap(VehiculeDto::idVehicule, v -> v, (a, b) -> a));

        List<RecommandationVehiculeResponse> picks = new ArrayList<>();
        Set<Long> vus = new LinkedHashSet<>();
        for (JsonNode item : parsed.path("recommandations")) {
            long id = item.path("idVehicule").asLong(-1);
            VehiculeDto v = candidatParId.get(id);
            if (v == null || !vus.add(id)) {
                continue;
            }
            int score = Math.max(60, Math.min(99, item.path("score").asInt(88)));
            String raison = item.path("raison").asText("").trim();
            if (raison.isEmpty()) {
                raison = "Recommandé selon votre profil et vos choix récents";
            }
            picks.add(toResponse(v, tarifs, score, raison));
            if (picks.size() >= MAX_RECOMMENDATIONS) {
                break;
            }
        }

        if (picks.isEmpty()) {
            return null;
        }
        String resume = parsed.path("resumeProfil").asText("").trim();
        if (resume.isEmpty()) {
            resume = construireResume(historique.size(), profil, req);
        }
        return new RecommandationTopResponse(modele, true, historique.size(), resume, picks);
    }

    private RecommandationTopResponse repliDeterministe(List<VehiculeDto> candidats,
                                                        Map<Long, BigDecimal> tarifs,
                                                        int totalReservations,
                                                        ProfilClient profil,
                                                        RecommandationRequest req) {
        record Scored(VehiculeDto v, int score, String raison) {}

        List<Scored> classes = new ArrayList<>();
        for (VehiculeDto v : candidats) {
            int score = 70;
            List<String> raisons = new ArrayList<>();

            String cat = lower(v.nomCategorie());
            String marque = lower(v.marque());
            String modele = lower(v.modele());
            Integer prix = prixEffectif(v, tarifs);

            if (profil.reservationsParVehicule().containsKey(v.idVehicule())) {
                int count = profil.reservationsParVehicule().get(v.idVehicule());
                score += Math.min(18, count * 9);
                raisons.add("modèle déjà choisi (" + count + "×)");
            }
            if (!cat.isEmpty() && profil.affiniteCategories().containsKey(cat)) {
                score += Math.min(15, profil.affiniteCategories().get(cat) * 6);
                raisons.add("catégorie " + v.nomCategorie() + " appréciée");
            }
            if (!marque.isEmpty() && profil.affiniteMarques().containsKey(marque)) {
                score += Math.min(12, profil.affiniteMarques().get(marque) * 5);
                raisons.add("marque " + v.marque());
            }
            if (req.vehiculesConsultesOrEmpty().contains(v.idVehicule())) {
                score += 8;
                raisons.add("consulté récemment");
            }
            for (String search : req.recherchesOrEmpty()) {
                String q = lower(search);
                if (!q.isEmpty() && (marque.contains(q) || modele.contains(q) || cat.contains(q))) {
                    score += 6;
                    raisons.add("correspond à « " + search + " »");
                    break;
                }
            }
            if (req.budgetMax() != null && req.budgetMax() > 0 && prix != null) {
                if (prix <= req.budgetMax()) {
                    score += 5;
                } else {
                    score -= 12;
                }
            }
            if (VehiculeClient.STATUT_DISPONIBLE.equalsIgnoreCase(v.statut())) {
                score += 4;
            }

            int clamped = Math.max(60, Math.min(99, score));
            String raison = raisons.isEmpty()
                    ? "Disponible immédiatement · " + (v.nomCategorie() != null ? v.nomCategorie() : "parc DriveAway")
                    : String.join(" · ", raisons);
            classes.add(new Scored(v, clamped, capitalize(raison)));
        }

        List<RecommandationVehiculeResponse> top3 = classes.stream()
                .sorted(Comparator.comparingInt(Scored::score).reversed()
                        .thenComparing(s -> Objects.requireNonNullElse(s.v().idVehicule(), Long.MAX_VALUE)))
                .limit(MAX_RECOMMENDATIONS)
                .map(s -> toResponse(s.v(), tarifs, s.score(), s.raison()))
                .toList();

        return new RecommandationTopResponse(
                "algorithme-historique",
                false,
                totalReservations,
                construireResume(totalReservations, profil, req),
                top3
        );
    }

    private static ProfilClient construireProfil(List<Reservation> historique,
                                                 Map<Long, VehiculeDto> parId,
                                                 RecommandationRequest req) {
        Map<Long, Integer> parVehicule = new HashMap<>();
        Map<String, Integer> parCat = new HashMap<>();
        Map<String, Integer> parMarque = new HashMap<>();

        for (Reservation r : historique) {
            if (r.getVehiculeId() != null) {
                parVehicule.merge(r.getVehiculeId(), 1, Integer::sum);
                VehiculeDto v = parId.get(r.getVehiculeId());
                if (v != null) {
                    if (v.nomCategorie() != null && !v.nomCategorie().isBlank()) {
                        parCat.merge(lower(v.nomCategorie()), 2, Integer::sum);
                    }
                    if (v.marque() != null && !v.marque().isBlank()) {
                        parMarque.merge(lower(v.marque()), 2, Integer::sum);
                    }
                }
            }
        }
        for (String c : req.categoriesPrefereesOrEmpty()) {
            if (c != null && !c.isBlank() && !"toutes".equalsIgnoreCase(c)) {
                parCat.merge(lower(c), 1, Integer::sum);
            }
        }
        for (String m : req.marquesPrefereesOrEmpty()) {
            if (m != null && !m.isBlank()) {
                parMarque.merge(lower(m), 1, Integer::sum);
            }
        }
        for (Long vId : req.vehiculesConsultesOrEmpty()) {
            VehiculeDto v = parId.get(vId);
            if (v != null) {
                if (v.nomCategorie() != null) parCat.merge(lower(v.nomCategorie()), 1, Integer::sum);
                if (v.marque() != null) parMarque.merge(lower(v.marque()), 1, Integer::sum);
            }
        }
        return new ProfilClient(parVehicule, parCat, parMarque);
    }

    private static String construireResume(int totalReservations, ProfilClient profil, RecommandationRequest req) {
        String topCat = profil.affiniteCategories().entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse(null);
        if (totalReservations > 0 && topCat != null) {
            return "Basé sur vos " + totalReservations + " réservation(s) et votre attrait pour la catégorie " + capitalize(topCat) + ".";
        }
        if (!req.categoriesPrefereesOrEmpty().isEmpty() || !req.marquesPrefereesOrEmpty().isEmpty()) {
            return "Sélection personnalisée d'après vos sélections récentes sur DriveAway.";
        }
        return "Notre sélection personnalisée parmi les véhicules immédiatement disponibles.";
    }

    private static RecommandationVehiculeResponse toResponse(VehiculeDto v,
                                                           Map<Long, BigDecimal> tarifs,
                                                           int score,
                                                           String raison) {
        return new RecommandationVehiculeResponse(
                v.idVehicule(),
                v.immatriculation(),
                v.marque(),
                v.modele(),
                v.nomCategorie(),
                v.annee(),
                v.kilometrage(),
                prixEffectif(v, tarifs),
                v.statut(),
                v.images() == null ? List.of() : v.images(),
                score,
                raison
        );
    }

    private static Integer prixEffectif(VehiculeDto v, Map<Long, BigDecimal> tarifs) {
        if (v.prixJournalier() != null && v.prixJournalier() > 0) {
            return v.prixJournalier();
        }
        BigDecimal officiel = v.idVehicule() == null ? null : tarifs.get(v.idVehicule());
        return officiel == null ? null : officiel.intValue();
    }

    private static String nettoyerJson(String raw) {
        String s = raw.trim();
        if (s.startsWith("```")) {
            int firstNewline = s.indexOf('\n');
            int lastFence = s.lastIndexOf("```");
            if (firstNewline > 0 && lastFence > firstNewline) {
                return s.substring(firstNewline + 1, lastFence).trim();
            }
        }
        return s;
    }

    private static String lower(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String capitalize(String value) {
        if (value == null || value.isEmpty()) return "";
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    private record ProfilClient(
            Map<Long, Integer> reservationsParVehicule,
            Map<String, Integer> affiniteCategories,
            Map<String, Integer> affiniteMarques
    ) {}
}
