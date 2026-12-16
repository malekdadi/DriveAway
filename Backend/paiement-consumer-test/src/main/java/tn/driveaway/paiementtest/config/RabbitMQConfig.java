package tn.driveaway.paiementtest.config;

import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {
    public static final String PAIEMENT_QUEUE = "paiementQueue";

    @Bean
    public Queue paiementQueue() {
        return new Queue(PAIEMENT_QUEUE, true);
    }
}
