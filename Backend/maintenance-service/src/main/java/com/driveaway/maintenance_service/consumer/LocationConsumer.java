package com.driveaway.maintenance_service.consumer;

import com.driveaway.maintenance_service.config.RabbitMQConfig;
import com.driveaway.maintenance_service.service.VidangeService;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

@Service
public class LocationConsumer {

    private final VidangeService vidangeService;

    public LocationConsumer(VidangeService vidangeService) {
        this.vidangeService = vidangeService;
    }

    @RabbitListener(queues = RabbitMQConfig.LOCATION_TERMINEE_QUEUE)
    public void recevoirRetourLocation(String message) {
        System.out.println("===========================");
        System.out.println(" NOUVELLE NOTIFICATION ");
        System.out.println("===========================");
        System.out.println(message);
        System.out.println("===========================");

        if (message != null && message.contains(":")) {
            try {
                String[] parts = message.split(":");
                Long vehiculeId = Long.parseLong(parts[0].trim());
                Integer kmRetour = Integer.parseInt(parts[1].trim());
                vidangeService.detecterEntretienAutomatique(vehiculeId, kmRetour);
            } catch (NumberFormatException e) {
                System.err.println("[LocationConsumer] Message mal formé ignoré : '" + message + "' (" + e.getMessage() + ")");
            }
        }
    }
}
