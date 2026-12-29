package com.driveaway.agence.messaging;

import com.driveaway.agence.config.RabbitMQConfig;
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
 * Publishes agency lifecycle notifications asynchronously to RabbitMQ:
 * - raw domain event on agence.queue
 * - normalized JSON notification on notification.user (consumed by notification-service Python/MongoDB).
 * Uses non-blocking fallbacks so CRUD operations succeed even when RabbitMQ is offline.
 */
@Service
public class AgenceEventProducer {

    private static final Logger log = LoggerFactory.getLogger(AgenceEventProducer.class);

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public AgenceEventProducer(RabbitTemplate rabbitTemplate, ObjectMapper objectMapper) {
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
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

    public void publierNotificationUtilisateur(String titre, String message, String type, String destinataire) {
        try {
            Map<String, String> payload = new LinkedHashMap<>();
            payload.put("destinataire", destinataire);
            payload.put("titre", titre);
            payload.put("message", message);
            payload.put("type", type);
            payload.put("sourceService", "agence-service");

            String json = objectMapper.writeValueAsString(payload);
            rabbitTemplate.convertAndSend(RabbitMQConfig.NOTIFICATION_USER_QUEUE, json);
            log.info("Notification JSON envoyee a RabbitMQ [{}] : {}", RabbitMQConfig.NOTIFICATION_USER_QUEUE, titre);
        } catch (AmqpException | JsonProcessingException ex) {
            log.warn("RabbitMQ indisponible, notification utilisateur non envoyee [{}] : {}",
                    RabbitMQConfig.NOTIFICATION_USER_QUEUE, ex.getMessage());
        }
    }
}
