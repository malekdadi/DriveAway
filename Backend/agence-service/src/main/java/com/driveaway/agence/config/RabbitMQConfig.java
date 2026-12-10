package com.driveaway.agence.config;

import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Declares the durable RabbitMQ queue used by agence-service events.
 */
@Configuration
public class RabbitMQConfig {

    public static final String AGENCE_QUEUE = "agence.queue";

    @Bean
    public Queue agenceQueue() {
        return new Queue(AGENCE_QUEUE, true);
    }
}
