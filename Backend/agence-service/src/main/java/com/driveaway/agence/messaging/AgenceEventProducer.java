package com.driveaway.agence.messaging;

import com.driveaway.agence.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

/**
 * Publishes agency lifecycle notifications asynchronously to RabbitMQ.
 * Uses a non-blocking fallback so CRUD operations succeed even when RabbitMQ is offline.
 */
@Service
public class AgenceEventProducer {

    private static final Logger log = LoggerFactory.getLogger(AgenceEventProducer.class);

    private final RabbitTemplate rabbitTemplate;

    public AgenceEventProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void envoyerNotification(String message) {
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.AGENCE_QUEUE, message);
            log.info("Notification envoyee a RabbitMQ [{}] : {}", RabbitMQConfig.AGENCE_QUEUE, message);
        } catch (AmqpException ex) {
            log.warn("RabbitMQ indisponible, notification non envoyee [{}] : {}",
                    RabbitMQConfig.AGENCE_QUEUE, ex.getMessage());
        }
    }
}
