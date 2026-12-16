package tn.esprit.user_service.messaging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.Queue;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class UserNotificationListener {

    private static final Logger log = LoggerFactory.getLogger(UserNotificationListener.class);

    @RabbitListener(queuesToDeclare = @Queue(name = "utilisateur.queue", durable = "true"))
    public void receiveUserNotification(String message) {
        log.info("Notification utilisateur recue sur [utilisateur.queue] : {}", message);
    }
}
