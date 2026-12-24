package com.driveaway.vehicule.consumer;

import com.driveaway.vehicule.config.RabbitMQConfig;
import com.driveaway.vehicule.service.VehiculeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Listens to asynchronous notifications from RabbitMQ queues
 * (local vehicule.queue, maintenance vehicule.immobilise, and reservation location.terminee).
 */
@Service
public class VehiculeConsumer {

    private static final Logger log = LoggerFactory.getLogger(VehiculeConsumer.class);
    private static final Pattern VEHICULE_ID_PATTERN = Pattern.compile("V[ée]hicule\\s*=\\s*(\\d+)", Pattern.CASE_INSENSITIVE);

    private final VehiculeService vehiculeService;

    public VehiculeConsumer(VehiculeService vehiculeService) {
        this.vehiculeService = vehiculeService;
    }

    @RabbitListener(queues = RabbitMQConfig.VEHICULE_QUEUE)
    public void recevoirNotificationVehicule(String message) {
        afficherNotification(RabbitMQConfig.VEHICULE_QUEUE, message);
    }

    @RabbitListener(queues = RabbitMQConfig.VEHICULE_IMMOBILISE_QUEUE)
    public void recevoirNotificationImmobilisation(String message) {
        afficherNotification(RabbitMQConfig.VEHICULE_IMMOBILISE_QUEUE, message);
        if (message == null || message.isBlank()) {
            return;
        }
        Matcher matcher = VEHICULE_ID_PATTERN.matcher(message);
        if (!matcher.find()) {
            return;
        }
        Long vehiculeId = Long.parseLong(matcher.group(1));
        String targetStatut = message.toUpperCase().contains("REMISE EN SERVICE") ? "DISPONIBLE" : "EN_MAINTENANCE";
        try {
            vehiculeService.updateStatut(vehiculeId, targetStatut);
            log.info("Statut du vehicule #{} mis a jour via RabbitMQ [{}] -> {}", vehiculeId, RabbitMQConfig.VEHICULE_IMMOBILISE_QUEUE, targetStatut);
        } catch (RuntimeException ex) {
            log.warn("Mise a jour statut ignoree pour vehicule #{} : {}", vehiculeId, ex.getMessage());
        }
    }

    @RabbitListener(queues = RabbitMQConfig.LOCATION_TERMINEE_QUEUE)
    public void recevoirNotificationLocationTerminee(String message) {
        afficherNotification(RabbitMQConfig.LOCATION_TERMINEE_QUEUE, message);
        if (message == null || !message.contains(":")) {
            return;
        }
        String[] parts = message.split(":");
        try {
            Long vehiculeId = Long.parseLong(parts[0].trim());
            Integer kmRetour = Integer.parseInt(parts[1].trim());
            vehiculeService.updateKilometrage(vehiculeId, kmRetour);
            vehiculeService.updateStatut(vehiculeId, "DISPONIBLE");
            log.info("Retour location applique via RabbitMQ [{}] : vehicule #{} -> {} km / DISPONIBLE",
                    RabbitMQConfig.LOCATION_TERMINEE_QUEUE, vehiculeId, kmRetour);
        } catch (RuntimeException ex) {
            log.warn("Message location.terminee ignore '{}' : {}", message, ex.getMessage());
        }
    }

    private void afficherNotification(String queue, String message) {
        log.info("===========================");
        log.info("   NOUVELLE NOTIFICATION   ");
        log.info("   Queue : {}", queue);
        log.info("===========================");
        log.info("{}", message);
        log.info("===========================");
    }
}
