package com.driveaway.agence.messaging;

import com.driveaway.agence.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

/**
 * Consumes asynchronous agency domain events from RabbitMQ.
 */
@Service
public class AgenceEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(AgenceEventConsumer.class);

    @RabbitListener(queues = RabbitMQConfig.AGENCE_QUEUE)
    public void recevoirNotificationAgence(String message) {
        log.info("===========================");
        log.info("   NOUVELLE NOTIFICATION   ");
        log.info("   Queue : {}", RabbitMQConfig.AGENCE_QUEUE);
        log.info("===========================");
        log.info("{}", message);
        log.info("===========================");
    }
}
