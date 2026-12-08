package com.driveaway.reservation.messaging;

import com.driveaway.reservation.config.RabbitMQConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class ReservationProducer {

    private static final Logger log = LoggerFactory.getLogger(ReservationProducer.class);

    private final RabbitTemplate rabbitTemplate;

    public ReservationProducer(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    /**
     * Publie le message texte "vehiculeId:kilometrageRetour" (ex. "1:10200") :
     * format lu par les consumers d'Achref et de Farah (message.split(":")).
     * Ne bloque jamais le retour du véhicule si RabbitMQ est arrêté.
     */
    public void publierLocationTerminee(Long vehiculeId, Integer kilometrageRetour) {
        String message = vehiculeId + ":" + kilometrageRetour;
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.LOCATION_TERMINEE_QUEUE, message);
            log.info("Message envoyé sur '{}' : {}", RabbitMQConfig.LOCATION_TERMINEE_QUEUE, message);
        } catch (AmqpException e) {
            log.warn("RabbitMQ indisponible, message '{}' non envoyé : {}", message, e.toString());
        }
    }
}
