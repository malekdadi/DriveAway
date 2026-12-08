package com.driveaway.reservation.config;

import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Queue écoutée par vehicule-service (VehiculeConsumer) et maintenance-service (LocationConsumer). */
@Configuration
public class RabbitMQConfig {

    public static final String LOCATION_TERMINEE_QUEUE = "location.terminee";

    @Bean
    public Queue locationTermineeQueue() {
        return new Queue(LOCATION_TERMINEE_QUEUE, true);
    }
}
