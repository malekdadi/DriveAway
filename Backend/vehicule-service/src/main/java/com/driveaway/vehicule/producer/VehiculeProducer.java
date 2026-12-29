package com.driveaway.vehicule.producer;

import com.driveaway.vehicule.config.RabbitMQConfig;
import com.driveaway.vehicule.model.Vehicule;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Publishes vehicle lifecycle notifications asynchronously to RabbitMQ:
 * - raw event on vehicule.queue (existing VehiculeConsumer)
 * - rich JSON user notification on notification.user (consumed by Flask + MongoDB notification-service).
 * Non-blocking fallback: logs a warning instead of failing CRUD if RabbitMQ is offline.
 */
@Service
public class VehiculeProducer {

    private static final Logger log = LoggerFactory.getLogger(VehiculeProducer.class);
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public VehiculeProducer(RabbitTemplate rabbitTemplate, ObjectMapper objectMapper) {
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
    }

    public void envoyerNotification(String message) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.VEHICULE_QUEUE, message);
            log.info("Notification envoyée à RabbitMQ [{}] : {}", RabbitMQConfig.VEHICULE_QUEUE, message);
        } catch (AmqpException ex) {
            log.warn("RabbitMQ indisponible, notification non envoyée [{}] : {}", RabbitMQConfig.VEHICULE_QUEUE, ex.getMessage());
        }
    }

    public void publierNotificationNouveauVehicule(Vehicule vehicule) {
        if (vehicule == null) {
            return;
        }
        try {
            String categorieNom = vehicule.getCategorie() != null ? vehicule.getCategorie().getNom() : "DriveAway";
            String label = vehicule.getMarque() + " " + vehicule.getModele();

            Map<String, Object> details = new LinkedHashMap<>();
            details.put("vehicule", label);
            details.put("categorie", categorieNom);
            details.put("immatriculation", vehicule.getImmatriculation());
            if (vehicule.getAnnee() != null) {
                details.put("annee", String.valueOf(vehicule.getAnnee()));
            }
            if (vehicule.getPrixJournalier() != null) {
                details.put("tarif", vehicule.getPrixJournalier() + " DT/jour");
            }
            if (vehicule.getStatut() != null) {
                details.put("statut", vehicule.getStatut());
            }

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("destinataire", "ALL_CLIENTS");
            payload.put("titre", "Nouveau véhicule ajouté : " + label);
            payload.put(
                    "message",
                    "Un nouveau véhicule " + label + " (" + categorieNom
                            + (vehicule.getAnnee() != null ? ", " + vehicule.getAnnee() : "")
                            + ", " + vehicule.getImmatriculation()
                            + (vehicule.getPrixJournalier() != null ? ", " + vehicule.getPrixJournalier() + " DT/jour" : "")
                            + ") est désormais disponible dans notre catalogue. Consultez sa fiche et réservez-le !"
            );
            payload.put("type", "VEHICULE");
            payload.put("sourceService", "vehicule-service");
            payload.put("priorite", "HAUTE");
            payload.put("actionUrl", "/vehicules");
            payload.put("actionLabel", "Découvrir ce véhicule");
            payload.put("details", details);

            String json = objectMapper.writeValueAsString(payload);
            rabbitTemplate.convertAndSend(RabbitMQConfig.NOTIFICATION_USER_QUEUE, json);
            log.info("Notification nouveau véhicule envoyée à RabbitMQ [{}] : {}", RabbitMQConfig.NOTIFICATION_USER_QUEUE, label);
        } catch (AmqpException | JsonProcessingException ex) {
            log.warn("RabbitMQ indisponible, notification nouveau véhicule non envoyée [{}] : {}",
                    RabbitMQConfig.NOTIFICATION_USER_QUEUE, ex.getMessage());
        }
    }
}
