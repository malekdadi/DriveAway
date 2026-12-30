package com.driveaway.maintenance_service.controller;

import com.driveaway.maintenance_service.domain.*;
import com.driveaway.maintenance_service.service.AdvancedMaintenanceService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/maintenance")
public class AdvancedMaintenanceController {
    private final AdvancedMaintenanceService service;
    public AdvancedMaintenanceController(AdvancedMaintenanceService service) { this.service = service; }

    @GetMapping("/plans") public List<MaintenancePlan> plans() { return service.plans(); }
    @GetMapping("/plans/vehicule/{id}") public List<MaintenancePlan> plans(@PathVariable Long id) { return service.plans(id); }
    @PostMapping("/plans") public MaintenancePlan savePlan(@RequestBody MaintenancePlan plan) { return service.savePlan(plan); }
    @PatchMapping("/plans/{id}") public MaintenancePlan updatePlan(@PathVariable Long id, @RequestBody MaintenancePlan plan) {
        plan.setId(id); return service.savePlan(plan);
    }
    @DeleteMapping("/plans/{id}") public ResponseEntity<Void> deletePlan(@PathVariable Long id) {
        service.deletePlan(id); return ResponseEntity.noContent().build();
    }

    @GetMapping("/alerts") public List<MaintenanceAlert> alerts() { return service.alerts(); }
    @GetMapping("/alerts/vehicule/{id}") public List<MaintenanceAlert> alerts(@PathVariable Long id) { return service.alerts(id); }
    @PostMapping("/alerts/scan") public ResponseEntity<Void> scan() { service.scanAlerts(); return ResponseEntity.ok().build(); }
    @PatchMapping("/alerts/{id}/resolve") public MaintenanceAlert resolve(@PathVariable Long id) { return service.resolve(id); }

    @GetMapping("/interventions/{id}/repair-order.pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) throws Exception {
        byte[] bytes = service.repairOrderPdf(id);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=ordre-reparation-" + id + ".pdf")
                .contentType(MediaType.APPLICATION_PDF).body(bytes);
    }

    @GetMapping("/interventions/{id}/repair-order.doc")
    public ResponseEntity<byte[]> word(@PathVariable Long id) {
        byte[] bytes = service.repairOrderWord(id);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=ordre-reparation-" + id + ".doc")
                .contentType(MediaType.parseMediaType("application/msword")).body(bytes);
    }

    @GetMapping("/interventions/{id}/repair-order.txt")
    public ResponseEntity<byte[]> text(@PathVariable Long id) {
        byte[] bytes = service.repairOrderText(id);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=ordre-reparation-" + id + ".txt")
                .contentType(MediaType.TEXT_PLAIN).body(bytes);
    }

    @GetMapping("/interventions/{id}/repair-order.csv")
    public ResponseEntity<byte[]> csv(@PathVariable Long id) {
        byte[] bytes = service.repairOrderCsv(id);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=ordre-reparation-" + id + ".csv")
                .contentType(MediaType.parseMediaType("text/csv")).body(bytes);
    }

    @GetMapping("/vehicles/{id}/qr")
    public ResponseEntity<byte[]> qr(@PathVariable Long id) throws Exception {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(service.qrCode(id));
    }

    @GetMapping("/vehicles/{id}/health-history")
    public Map<String,Object> history(@PathVariable Long id) { return service.healthHistory(id); }

    @GetMapping("/interventions/{id}/quotes")
    public List<Quote> quotes(@PathVariable Long id) { return service.quotes(id); }
    @PostMapping("/interventions/{id}/quotes")
    public Quote saveQuote(@PathVariable Long id, @RequestBody Quote quote) {
        quote.setInterventionId(id); return service.saveQuote(quote);
    }
    @GetMapping("/interventions/{id}/quotes/recommend")
    public Quote recommend(@PathVariable Long id) { return service.recommend(id); }
    @PatchMapping("/quotes/{id}/select")
    public Quote select(@PathVariable Long id) { return service.selectQuote(id); }
}
