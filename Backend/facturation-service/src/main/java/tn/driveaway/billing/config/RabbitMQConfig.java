package tn.driveaway.billing.config;

import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {
    public static final String PAIEMENT_QUEUE = "paiementQueue";
    public static final String NOTIFICATION_QUEUE = "notification.user";

    @Bean
    public Queue paiementQueue() {
        return new Queue(PAIEMENT_QUEUE, true);
    }

    @Bean
    public Queue notificationUserQueue() {
        return new Queue(NOTIFICATION_QUEUE, true);
    }
}
