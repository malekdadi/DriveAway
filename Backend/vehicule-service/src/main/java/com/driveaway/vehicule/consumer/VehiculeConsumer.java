package com.driveaway.vehicule.consumer;

import com.driveaway.vehicule.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

/**
 * Listens to asynchronous notifications from RabbitMQ queues
 * (local vehicule.queue, maintenance vehicule.immobilise, and reservation location.terminee).
 */
@Service
public class VehiculeConsumer {

    private static final Logger log = LoggerFactory.getLogger(VehiculeConsumer.class);

    @RabbitListener(queues = RabbitMQConfig.VEHICULE_QUEUE)
    public void recevoirNotificationVehicule(String message) {
        afficherNotification(RabbitMQConfig.VEHICULE_QUEUE, message);
    }

    @RabbitListener(queues = RabbitMQConfig.VEHICULE_IMMOBILISE_QUEUE)
    public void recevoirNotificationImmobilisation(String message) {
        afficherNotification(RabbitMQConfig.VEHICULE_IMMOBILISE_QUEUE, message);
    }

    @RabbitListener(queues = RabbitMQConfig.LOCATION_TERMINEE_QUEUE)
    public void recevoirNotificationLocationTerminee(String message) {
        afficherNotification(RabbitMQConfig.LOCATION_TERMINEE_QUEUE, message);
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
