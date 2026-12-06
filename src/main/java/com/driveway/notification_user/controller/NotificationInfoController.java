package com.driveway.notification_user.controller;

import com.driveway.notification_user.config.RabbitMQConfig;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notification User — Statut & Architecture",
        description = """
                Microservice `notification-user` (port 8087) — Consumer RabbitMQ pur.
                Ce service **n'expose pas d'endpoints REST métier** : il écoute deux queues RabbitMQ
                et affiche les messages reçus dans sa console.
                
                ### 📨 Queues écoutées
                | Queue | Émetteur | Contenu |
                |---|---|---|
                | `notification.user` | maintenance-service | Remise en service d'un véhicule |
                | `vehicule.immobilise` | maintenance-service | Alerte immobilisation véhicule |
                
                ### 🔁 Communication asynchrone — comment tester
                1. Démarrez RabbitMQ → `http://localhost:15672`
                2. Démarrez ce service (port 8087) — les queues sont déclarées au démarrage
                3. Dans **maintenance-service**, appelez `POST /api/maintenance/interventions`
                4. Console de ce service affiche : `ALERTE IMMOBILISATION MAINTENANCE`
                5. Dans **maintenance-service**, appelez `PATCH /api/maintenance/immobilisations/{id}/lever`
                6. Console de ce service affiche : `NOTIFICATION UTILISATEUR`
                
                ### ⚡ Test de durabilité des queues (messages persistants)
                1. **Arrêtez** ce service
                2. Créez une intervention dans maintenance-service → le message est mis en attente
                3. Vérifiez `http://localhost:15672` → Queue `vehicule.immobilise` → **Ready = 1**
                4. **Redémarrez** ce service → le message est consommé automatiquement
                """)
public class NotificationInfoController {

    @Operation(summary = "Statut du service et configuration des queues RabbitMQ",
            description = "Retourne l'état du service, les queues écoutées et les compteurs de messages reçus depuis le démarrage.")
    @ApiResponse(responseCode = "200",
            description = "✅ Service opérationnel",
            content = @Content(examples = @ExampleObject(value = """
                    {
                      "service": "notification-user",
                      "port": 8087,
                      "statut": "UP",
                      "timestamp": "2026-12-05T10:00:00",
                      "queues_ecoutees": ["notification.user", "vehicule.immobilise"],
                      "description": "Consumer RabbitMQ actif — en attente de messages"
                    }
                    """)))
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getStatus() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("service", "notification-user");
        status.put("port", 8087);
        status.put("statut", "UP");
        status.put("timestamp", LocalDateTime.now().toString());
        status.put("queues_ecoutees", List.of(
                RabbitMQConfig.NOTIFICATION_USER_QUEUE,
                RabbitMQConfig.VEHICULE_IMMOBILISE_QUEUE));
        status.put("description", "Consumer RabbitMQ actif — en attente de messages");
        return ResponseEntity.ok(status);
    }

    @Operation(summary = "Architecture complète de communication asynchrone",
            description = "Retourne le schéma de communication RabbitMQ entre maintenance-service et notification-user.")
    @ApiResponse(responseCode = "200", description = "✅ Architecture retournée")
    @GetMapping("/architecture")
    public ResponseEntity<Map<String, Object>> getArchitecture() {
        Map<String, Object> arch = new LinkedHashMap<>();
        arch.put("type_communication", "Asynchrone — Message Broker RabbitMQ");
        arch.put("broker", "RabbitMQ localhost:5672 | console: localhost:15672");

        Map<String, String> queues = new LinkedHashMap<>();
        queues.put("vehicule.immobilise",
                "maintenance-service → notification-user | Déclencheur: POST /interventions ou POST /immobilisations");
        queues.put("notification.user",
                "maintenance-service → notification-user | Déclencheur: PATCH /immobilisations/{id}/lever");
        queues.put("location.terminee",
                "reservation-service → maintenance-service | Déclencheur: retour de location");
        arch.put("queues", queues);

        Map<String, String> avantages = new LinkedHashMap<>();
        avantages.put("durabilite",  "Queues déclarées durable=true → messages survivent au redémarrage");
        avantages.put("decouplage",  "maintenance-service n'attend pas notification-user");
        avantages.put("resilience",  "Si notification-user est DOWN, les messages s'accumulent et sont consommés au redémarrage");
        arch.put("avantages", avantages);

        return ResponseEntity.ok(arch);
    }
}
