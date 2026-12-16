package tn.driveaway.paiementtest.consumer;

import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;
import tn.driveaway.paiementtest.config.RabbitMQConfig;

@Service
public class PaiementConsumer {
    @RabbitListener(queues = RabbitMQConfig.PAIEMENT_QUEUE)
    public void recevoirNotification(String message) {
        System.out.println("===========================");
        System.out.println("    NOUVELLE NOTIFICATION");
        System.out.println("===========================");
        System.out.println(message);
        System.out.println("===========================");
    }
}
