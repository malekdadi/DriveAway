package tn.driveaway.billing.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

@Service
public class PaiementProducer {
    private static final Logger LOGGER = LoggerFactory.getLogger(PaiementProducer.class);
    private final RabbitTemplate rabbitTemplate;

    public PaiementProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void envoyerNotification(String message) {
        CorrelationData confirmation = new CorrelationData();
        try {
            rabbitTemplate.convertAndSend("", "paiementQueue", message, confirmation);
            confirmation.getFuture().whenComplete((result, failure) -> {
                if (failure != null) {
                    LOGGER.error("Échec de confirmation RabbitMQ pour {}", message, failure);
                } else if (!result.isAck() || confirmation.getReturned() != null) {
                    LOGGER.error("Notification non acheminée vers paiementQueue pour {}", message);
                } else {
                    LOGGER.info("Notification envoyée à RabbitMQ : {}", message);
                }
            });
        } catch (AmqpException failure) {
            LOGGER.error("Échec de publication RabbitMQ pour {}", message, failure);
        }
    }
}
