package tn.esprit.user_service.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import tn.esprit.user_service.entity.User;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class UserNotificationProducer {

    private static final Logger log = LoggerFactory.getLogger(UserNotificationProducer.class);
    public static final String NOTIFICATION_QUEUE = "notification.user";

    private final RabbitTemplate rabbitTemplate;

    public UserNotificationProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void envoyerNotificationJson(User user, String titre, String message, String type) {
        if (user == null) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("destinataire", user.getEmail());
        payload.put("titre", titre);
        payload.put("message", message);
        payload.put("type", type);
        payload.put("sourceService", "utilisateur-service");

        try {
            rabbitTemplate.convertAndSend(NOTIFICATION_QUEUE, payload);
        } catch (AmqpException ex) {
            log.warn("Impossible de publier vers [{}] (RabbitMQ indisponible) : {}", NOTIFICATION_QUEUE, ex.getMessage());
        }
    }
}
