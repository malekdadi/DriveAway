package com.driveaway.vehicule.producer;

import com.driveaway.vehicule.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

/**
 * Publishes vehicle lifecycle notifications asynchronously to RabbitMQ.
 * Non-blocking fallback: logs a warning instead of failing CRUD if RabbitMQ is offline.
 */
@Service
public class VehiculeProducer {

    private static final Logger log = LoggerFactory.getLogger(VehiculeProducer.class);
    private final RabbitTemplate rabbitTemplate;

    public VehiculeProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void envoyerNotification(String message) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.VEHICULE_QUEUE, message);
            log.info("Notification envoyée à RabbitMQ [{}] : {}", RabbitMQConfig.VEHICULE_QUEUE, message);
        } catch (AmqpException ex) {
            log.warn("RabbitMQ indisponible, notification non envoyée [{}] : {}", RabbitMQConfig.VEHICULE_QUEUE, ex.getMessage());
        }
    }
}
