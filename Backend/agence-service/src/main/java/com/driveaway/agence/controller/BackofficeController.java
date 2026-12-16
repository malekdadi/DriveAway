package com.driveaway.agence.controller;

import com.driveaway.agence.dto.*;
import com.driveaway.agence.model.StatutAgence;
import com.driveaway.agence.model.TypePointRetrait;
import com.driveaway.agence.service.AgenceService;
import com.driveaway.agence.service.PointRetraitService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Thymeleaf Backoffice UI controller aligned with vehicule-service Backoffice architecture.
 */
@Controller
@RequestMapping("/agence-backoffice")
public class BackofficeController {

    private final AgenceService agenceService;
    private final PointRetraitService pointRetraitService;
    private final Validator validator;

    public BackofficeController(AgenceService agenceService,
                                PointRetraitService pointRetraitService,
                                Validator validator) {
        this.agenceService = agenceService;
        this.pointRetraitService = pointRetraitService;
        this.validator = validator;
    }

    // ==================== Dashboard ====================

    @GetMapping({"", "/"})
    public String dashboard(Model model) {
        ReseauStatistiquesResponse stats = agenceService.getStatistiques();
        List<AgenceResponse> agences = agenceService.findAll(
                null, null, null, null, null, null, null, null, null, "id", "asc"
        );
        List<PointRetraitResponse> points = pointRetraitService.findAll(null, null, null, null, null, null);

        model.addAttribute("stats", stats);
        model.addAttribute("agences", agences);
        model.addAttribute("recentPoints", points.stream().limit(6).toList());
        model.addAttribute("activePage", "dashboard");
        model.addAttribute("pageTitle", "Dashboard Agences - DriveAway");
        model.addAttribute("contentTemplate", "dashboard");
        return "layout";
    }

    // ==================== Agences ====================

    @GetMapping("/agences")
    public String listAgences(Model model) {
        List<AgenceResponse> agences = agenceService.findAll(
                null, null, null, null, null, null, null, null, null, "id", "asc"
        );
        List<String> villes = agences.stream()
                .map(AgenceResponse::ville)
                .distinct()
                .sorted()
                .toList();

        model.addAttribute("agences", agences);
        model.addAttribute("villes", villes);
        model.addAttribute("statuts", StatutAgence.values());
        model.addAttribute("activePage", "agences");
        model.addAttribute("pageTitle", "Agences - DriveAway");
        model.addAttribute("contentTemplate", "agences");
        return "layout";
    }

    @GetMapping("/agences/new")
    public String newAgence(Model model) {
        AgenceFormDTO form = new AgenceFormDTO();
        form.setStatut(StatutAgence.ACTIVE);
        form.setHeureOuverture(LocalTime.of(8, 0));
        form.setHeureFermeture(LocalTime.of(19, 0));
        form.setJoursOuverture("LUN,MAR,MER,JEU,VEN,SAM");

        model.addAttribute("agence", form);
        model.addAttribute("statuts", StatutAgence.values());
        model.addAttribute("activePage", "agences");
        model.addAttribute("pageTitle", "Nouvelle agence - DriveAway");
        model.addAttribute("contentTemplate", "agence-form");
        return "layout";
    }

    @GetMapping("/agences/edit/{id}")
    public String editAgence(@PathVariable Long id, Model model, RedirectAttributes ra) {
        try {
            AgenceResponse a = agenceService.findById(id);
            AgenceFormDTO form = new AgenceFormDTO();
            form.setId(a.id());
            form.setNom(a.nom());
            form.setAdresse(a.adresse());
            form.setVille(a.ville());
            form.setTelephone(a.telephone());
            form.setHeureOuverture(a.heureOuverture());
            form.setHeureFermeture(a.heureFermeture());
            form.setOuvert24h(Boolean.TRUE.equals(a.ouvert24h()));
            form.setJoursOuverture(a.joursOuverture());
            form.setStatut(a.statut());
            form.setLatitude(a.latitude());
            form.setLongitude(a.longitude());

            model.addAttribute("agence", form);
            model.addAttribute("statuts", StatutAgence.values());
            model.addAttribute("activePage", "agences");
            model.addAttribute("pageTitle", "Modifier agence - DriveAway");
            model.addAttribute("contentTemplate", "agence-form");
            return "layout";
        } catch (Exception ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/agence-backoffice/agences";
        }
    }

    @PostMapping("/agences/save")
    public String saveAgence(@ModelAttribute AgenceFormDTO form, RedirectAttributes ra) {
        try {
            LocalTime ouverture = form.isOuvert24h()
                    ? LocalTime.MIDNIGHT
                    : (form.getHeureOuverture() != null ? form.getHeureOuverture() : LocalTime.of(8, 0));
            LocalTime fermeture = form.isOuvert24h()
                    ? LocalTime.of(23, 59, 59)
                    : (form.getHeureFermeture() != null ? form.getHeureFermeture() : LocalTime.of(19, 0));

            AgenceRequest request = new AgenceRequest(
                    form.getNom(),
                    form.getAdresse(),
                    form.getVille(),
                    form.getTelephone(),
                    ouverture,
                    fermeture,
                    form.isOuvert24h(),
                    form.getJoursOuverture(),
                    form.getStatut(),
                    form.getLatitude(),
                    form.getLongitude()
            );

            String validationError = validatePayload(request);
            if (validationError != null) {
                ra.addFlashAttribute("error", validationError);
                return form.getId() != null
                        ? "redirect:/agence-backoffice/agences/edit/" + form.getId()
                        : "redirect:/agence-backoffice/agences/new";
            }

            if (form.getId() != null) {
                agenceService.update(form.getId(), request);
                ra.addFlashAttribute("success", "Agence modifiée avec succès");
            } else {
                agenceService.create(request);
                ra.addFlashAttribute("success", "Agence créée avec succès");
            }
        } catch (Exception ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/agence-backoffice/agences";
    }

    @PostMapping("/agences/statut/{id}")
    public String updateAgenceStatut(@PathVariable Long id,
                                     @RequestParam StatutAgence statut,
                                     RedirectAttributes ra) {
        try {
            agenceService.updateStatut(id, statut);
            ra.addFlashAttribute("success", "Statut de l'agence mis à jour : " + statut.name());
        } catch (Exception ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/agence-backoffice/agences";
    }

    @PostMapping("/agences/delete/{id}")
    public String deleteAgence(@PathVariable Long id, RedirectAttributes ra) {
        try {
            agenceService.delete(id);
            ra.addFlashAttribute("success", "Agence supprimée avec succès");
        } catch (Exception ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/agence-backoffice/agences";
    }

    // ==================== Points de retrait ====================

    @GetMapping("/points")
    public String listPoints(@RequestParam(required = false) Long agenceId, Model model) {
        List<AgenceResponse> agences = agenceService.findAll(
                null, null, null, null, null, null, null, null, null, "id", "asc"
        );
        List<PointRetraitResponse> points = agenceId != null
                ? pointRetraitService.findByAgence(agenceId, null, null, null, null, null)
                : pointRetraitService.findAll(null, null, null, null, null, null);

        model.addAttribute("points", points);
        model.addAttribute("agences", agences);
        model.addAttribute("selectedAgenceId", agenceId);
        model.addAttribute("typesPoint", TypePointRetrait.values());
        model.addAttribute("activePage", "points");
        model.addAttribute("pageTitle", "Points de retrait - DriveAway");
        model.addAttribute("contentTemplate", "points");
        return "layout";
    }

    @GetMapping("/points/new")
    public String newPoint(@RequestParam(required = false) Long agenceId, Model model) {
        List<AgenceResponse> agences = agenceService.findAll(
                null, null, null, null, null, null, null, null, null, "id", "asc"
        );
        PointRetraitFormDTO form = new PointRetraitFormDTO();
        form.setAgenceId(agenceId != null ? agenceId : (agences.isEmpty() ? null : agences.get(0).id()));
        form.setTypePoint(TypePointRetrait.CENTRE_VILLE);
        form.setRetraitAutorise(true);
        form.setRetourAutorise(true);
        form.setActif(true);
        form.setCapaciteMax(20);

        model.addAttribute("point", form);
        model.addAttribute("agences", agences);
        model.addAttribute("typesPoint", TypePointRetrait.values());
        model.addAttribute("activePage", "points");
        model.addAttribute("pageTitle", "Nouveau point de retrait - DriveAway");
        model.addAttribute("contentTemplate", "point-form");
        return "layout";
    }

    @GetMapping("/points/edit/{agenceId}/{pointId}")
    public String editPoint(@PathVariable Long agenceId,
                            @PathVariable Long pointId,
                            Model model,
                            RedirectAttributes ra) {
        try {
            PointRetraitResponse p = pointRetraitService.findById(agenceId, pointId);
            PointRetraitFormDTO form = new PointRetraitFormDTO();
            form.setId(p.id());
            form.setAgenceId(p.agenceId());
            form.setNom(p.nom());
            form.setAdresse(p.adresse());
            form.setTypePoint(p.typePoint());
            form.setRetraitAutorise(Boolean.TRUE.equals(p.retraitAutorise()));
            form.setRetourAutorise(Boolean.TRUE.equals(p.retourAutorise()));
            form.setAutreVilleAutorise(Boolean.TRUE.equals(p.autreVilleAutorise()));
            form.setActif(Boolean.TRUE.equals(p.actif()));
            form.setCapaciteMax(p.capaciteMax());
            form.setInstructionsAcces(p.instructionsAcces());
            form.setLatitude(p.latitude());
            form.setLongitude(p.longitude());

            model.addAttribute("point", form);
            model.addAttribute("agences", agenceService.findAll(
                    null, null, null, null, null, null, null, null, null, "id", "asc"
            ));
            model.addAttribute("typesPoint", TypePointRetrait.values());
            model.addAttribute("activePage", "points");
            model.addAttribute("pageTitle", "Modifier point de retrait - DriveAway");
            model.addAttribute("contentTemplate", "point-form");
            return "layout";
        } catch (Exception ex) {
            ra.addFlashAttribute("error", ex.getMessage());
            return "redirect:/agence-backoffice/points";
        }
    }

    @PostMapping("/points/save")
    public String savePoint(@ModelAttribute PointRetraitFormDTO form, RedirectAttributes ra) {
        try {
            if (form.getAgenceId() == null) {
                ra.addFlashAttribute("error", "Veuillez sélectionner une agence de rattachement.");
                return "redirect:/agence-backoffice/points/new";
            }

            PointRetraitRequest request = new PointRetraitRequest(
                    form.getNom(),
                    form.getAdresse(),
                    form.getTypePoint(),
                    form.isRetraitAutorise(),
                    form.isRetourAutorise(),
                    form.isAutreVilleAutorise(),
                    form.isActif(),
                    form.getCapaciteMax(),
                    form.getInstructionsAcces(),
                    form.getLatitude(),
                    form.getLongitude()
            );

            String validationError = validatePayload(request);
            if (validationError != null) {
                ra.addFlashAttribute("error", validationError);
                return form.getId() != null
                        ? "redirect:/agence-backoffice/points/edit/" + form.getAgenceId() + "/" + form.getId()
                        : "redirect:/agence-backoffice/points/new?agenceId=" + form.getAgenceId();
            }

            if (form.getId() != null) {
                pointRetraitService.update(form.getAgenceId(), form.getId(), request);
                ra.addFlashAttribute("success", "Point de retrait modifié avec succès");
            } else {
                pointRetraitService.create(form.getAgenceId(), request);
                ra.addFlashAttribute("success", "Point de retrait ajouté avec succès");
            }
        } catch (Exception ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/agence-backoffice/points";
    }

    @PostMapping("/points/delete/{agenceId}/{pointId}")
    public String deletePoint(@PathVariable Long agenceId,
                              @PathVariable Long pointId,
                              RedirectAttributes ra) {
        try {
            pointRetraitService.delete(agenceId, pointId);
            ra.addFlashAttribute("success", "Point de retrait supprimé avec succès");
        } catch (Exception ex) {
            ra.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/agence-backoffice/points";
    }

    // ==================== Carte & Mapping ====================

    @GetMapping("/carte")
    public String carteReseau(Model model) {
        model.addAttribute("carte", agenceService.getCarteReseau());
        model.addAttribute("activePage", "carte");
        model.addAttribute("pageTitle", "Carte & Mapping Réseau - DriveAway");
        model.addAttribute("contentTemplate", "carte");
        return "layout";
    }

    // ==================== Outils Metier & Inter-Services ====================

    @GetMapping("/outils")
    public String outilsMetier(
            @RequestParam(required = false) Long ouvertureAgenceId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime dateHeure,
            @RequestParam(required = false) Long retourAgenceId,
            @RequestParam(defaultValue = "false") boolean autreVille,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(defaultValue = "30") double rayonKm,
            @RequestParam(defaultValue = "true") boolean activeUniquement,
            @RequestParam(required = false) Long flotteAgenceId,
            Model model) {

        List<AgenceResponse> agences = agenceService.findAll(
                null, null, null, null, null, null, null, null, null, "id", "asc"
        );
        Long defaultId = agences.isEmpty() ? null : agences.get(0).id();

        Long selectedOuvertureId = ouvertureAgenceId != null ? ouvertureAgenceId : defaultId;
        Long selectedRetourId = retourAgenceId != null ? retourAgenceId : defaultId;
        Long selectedFlotteId = flotteAgenceId != null ? flotteAgenceId : defaultId;
        double selectedLat = latitude != null ? latitude : 36.8510;
        double selectedLon = longitude != null ? longitude : 10.2272;

        if (selectedOuvertureId != null) {
            try {
                model.addAttribute("ouvertureResult", agenceService.verifierOuverture(selectedOuvertureId, dateHeure));
            } catch (Exception ex) {
                model.addAttribute("error", ex.getMessage());
            }
        }
        if (selectedRetourId != null) {
            try {
                model.addAttribute("retourResult", agenceService.verifierRetourAutorise(selectedRetourId, autreVille));
            } catch (Exception ex) {
                model.addAttribute("error", ex.getMessage());
            }
        }
        try {
            model.addAttribute("proximiteResult",
                    agenceService.findProximite(selectedLat, selectedLon, rayonKm, activeUniquement));
        } catch (Exception ex) {
            model.addAttribute("error", ex.getMessage());
        }
        if (selectedFlotteId != null) {
            try {
                model.addAttribute("flotteResult", agenceService.getFlotteDisponible(selectedFlotteId));
            } catch (Exception ex) {
                model.addAttribute("error", ex.getMessage());
            }
        }

        model.addAttribute("agences", agences);
        model.addAttribute("ouvertureAgenceId", selectedOuvertureId);
        model.addAttribute("dateHeure", dateHeure);
        model.addAttribute("retourAgenceId", selectedRetourId);
        model.addAttribute("autreVille", autreVille);
        model.addAttribute("latitude", selectedLat);
        model.addAttribute("longitude", selectedLon);
        model.addAttribute("rayonKm", rayonKm);
        model.addAttribute("activeUniquement", activeUniquement);
        model.addAttribute("flotteAgenceId", selectedFlotteId);
        model.addAttribute("activePage", "outils");
        model.addAttribute("pageTitle", "Outils Métier & Inter-Services - DriveAway");
        model.addAttribute("contentTemplate", "outils-metier");
        return "layout";
    }

    private <T> String validatePayload(T payload) {
        Set<ConstraintViolation<T>> violations = validator.validate(payload);
        if (violations.isEmpty()) {
            return null;
        }
        return violations.stream()
                .map(ConstraintViolation::getMessage)
                .collect(Collectors.joining(" · "));
    }
}
