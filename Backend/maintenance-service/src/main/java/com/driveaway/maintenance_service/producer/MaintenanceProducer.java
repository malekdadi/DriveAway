package com.driveaway.maintenance_service.producer;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
public class MaintenanceProducer {

    private final RabbitTemplate rabbitTemplate;

    public MaintenanceProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void notifierImmobilisation(String message) {
        rabbitTemplate.convertAndSend("vehicule.immobilise", message);
        System.out.println("Notification envoyée à RabbitMQ [vehicule.immobilise] : " + message);
    }

    public void notifierUtilisateur(String message) {
        rabbitTemplate.convertAndSend("notification.user", message);
        System.out.println("Notification envoyée à RabbitMQ [notification.user] : " + message);
    }
}
