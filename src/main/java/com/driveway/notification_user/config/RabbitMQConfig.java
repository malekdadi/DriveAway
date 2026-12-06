package com.driveway.notification_user.config;

import org.springframework.amqp.core.Queue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String NOTIFICATION_USER_QUEUE = "notification.user";
    public static final String VEHICULE_IMMOBILISE_QUEUE = "vehicule.immobilise";

    @Bean
    public Queue notificationUserQueue() {
        return new Queue(NOTIFICATION_USER_QUEUE, true);
    }

    @Bean
    public Queue vehiculeImmobiliseQueue() {
        return new Queue(VEHICULE_IMMOBILISE_QUEUE, true);
    }
}
