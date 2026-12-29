package com.driveaway.vehicule.config;

import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Declares durable RabbitMQ queues consumed/produced by vehicule-service.
 * Matches team-wide queue names (including maintenance-service's vehicule.immobilise).
 */
@Configuration
public class RabbitMQConfig {

    public static final String VEHICULE_QUEUE = "vehicule.queue";
    public static final String VEHICULE_IMMOBILISE_QUEUE = "vehicule.immobilise";
    public static final String LOCATION_TERMINEE_QUEUE = "location.terminee";
    public static final String NOTIFICATION_USER_QUEUE = "notification.user";

    @Bean
    public Queue vehiculeQueue() {
        return new Queue(VEHICULE_QUEUE, true);
    }

    @Bean
    public Queue vehiculeImmobiliseQueue() {
        return new Queue(VEHICULE_IMMOBILISE_QUEUE, true);
    }

    @Bean
    public Queue locationTermineeQueue() {
        return new Queue(LOCATION_TERMINEE_QUEUE, true);
    }

    @Bean
    public Queue notificationUserQueue() {
        return new Queue(NOTIFICATION_USER_QUEUE, true);
    }
}
