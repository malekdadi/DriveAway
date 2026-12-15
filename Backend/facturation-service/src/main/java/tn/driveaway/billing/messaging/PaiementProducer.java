package tn.driveaway.billing.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import tn.driveaway.billing.config.RabbitMQConfig;

@Service
public class PaiementProducer {
    private static final Logger LOGGER = LoggerFactory.getLogger(PaiementProducer.class);
    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public PaiementProducer(RabbitTemplate rabbitTemplate, ObjectMapper objectMapper) {
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
    }

    public void envoyerNotification(String message) {
        CorrelationData confirmation = new CorrelationData();
        try {
            rabbitTemplate.convertAndSend("", RabbitMQConfig.PAIEMENT_QUEUE, message, confirmation);
            confirmation.getFuture().whenComplete((result, failure) -> {
                if (failure != null) {
                    LOGGER.error("Échec de confirmation RabbitMQ pour {}", message, failure);
                } else if (!result.isAck() || confirmation.getReturned() != null) {
                    LOGGER.warn("Notification non acheminée vers {} pour {}", RabbitMQConfig.PAIEMENT_QUEUE, message);
                } else {
                    LOGGER.info("Notification envoyée à RabbitMQ [{}] : {}", RabbitMQConfig.PAIEMENT_QUEUE, message);
                }
            });
        } catch (AmqpException failure) {
            LOGGER.warn("RabbitMQ indisponible pour [{}] : {}", RabbitMQConfig.PAIEMENT_QUEUE, failure.getMessage());
        }

        // Broadcast also to common notification-service queue (Python Flask + MongoDB :8088)
        try {
            String jsonEvent = objectMapper.writeValueAsString(Map.of(
                "titre", "Paiement confirmé",
                "message", message,
                "type", "PAIEMENT",
                "canal", "EMAIL",
                "sourceService", "facturation-service"
            ));
            rabbitTemplate.convertAndSend("", RabbitMQConfig.NOTIFICATION_QUEUE, jsonEvent);
        } catch (AmqpException | JsonProcessingException ex) {
            LOGGER.debug("Diffusion vers {} ignorée : {}", RabbitMQConfig.NOTIFICATION_QUEUE, ex.getMessage());
        }
    }
}
