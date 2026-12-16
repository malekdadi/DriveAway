package com.driveaway.maintenance_service.config;

import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String VEHICULE_IMMOBILISE_QUEUE = "vehicule.immobilise";
    public static final String LOCATION_TERMINEE_QUEUE   = "location.terminee";
    public static final String NOTIFICATION_USER_QUEUE   = "notification.user";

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
