package com.driveway.notification_user.consumer;

import com.driveway.notification_user.config.RabbitMQConfig;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

@Service
public class NotificationConsumer {

    @RabbitListener(queues = RabbitMQConfig.NOTIFICATION_USER_QUEUE)
    public void recevoirNotificationGenerale(String message) {
        afficher("NOTIFICATION UTILISATEUR", message);
    }

    @RabbitListener(queues = RabbitMQConfig.VEHICULE_IMMOBILISE_QUEUE)
    public void recevoirNotificationImmobilisation(String message) {
        afficher("ALERTE IMMOBILISATION MAINTENANCE", message);
    }

    private void afficher(String titre, String message) {
        System.out.println("=================================");
        System.out.println(" " + titre + " ");
        System.out.println("=================================");
        System.out.println(message);
        System.out.println("=================================");
    }
}
