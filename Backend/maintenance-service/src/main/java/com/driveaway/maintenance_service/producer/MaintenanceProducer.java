package com.driveaway.maintenance_service.producer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
public class MaintenanceProducer {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceProducer.class);
    private final RabbitTemplate rabbitTemplate;

    public MaintenanceProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void notifierImmobilisation(String message) {
        try {
            rabbitTemplate.convertAndSend("vehicule.immobilise", message);
            log.info("Notification envoyée à RabbitMQ [vehicule.immobilise] : {}", message);
        } catch (AmqpException ex) {
            log.warn("RabbitMQ indisponible, notification [vehicule.immobilise] ignorée : {}", ex.getMessage());
        }
    }

    public void notifierUtilisateur(String message) {
        try {
            rabbitTemplate.convertAndSend("notification.user", message);
            log.info("Notification envoyée à RabbitMQ [notification.user] : {}", message);
        } catch (AmqpException ex) {
            log.warn("RabbitMQ indisponible, notification [notification.user] ignorée : {}", ex.getMessage());
        }
    }
}
