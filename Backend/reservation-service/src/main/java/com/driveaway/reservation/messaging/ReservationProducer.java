package com.driveaway.reservation.messaging;

import com.driveaway.reservation.client.UserClient;
import com.driveaway.reservation.config.RabbitMQConfig;
import com.driveaway.reservation.dto.ContratEnRetardResponse;
import com.driveaway.reservation.dto.flotte.TransfertObligatoire;
import com.driveaway.reservation.model.Reservation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;

@Component
public class ReservationProducer {

    private static final Logger log = LoggerFactory.getLogger(ReservationProducer.class);

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;
    private final UserClient userClient;

    public ReservationProducer(RabbitTemplate rabbitTemplate, ObjectMapper objectMapper) {
        this(rabbitTemplate, objectMapper, null);
    }

    @Autowired
    public ReservationProducer(RabbitTemplate rabbitTemplate, ObjectMapper objectMapper, UserClient userClient) {
        this.rabbitTemplate = rabbitTemplate;
        this.objectMapper = objectMapper;
        this.userClient = userClient;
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

    // ---------- Événements métier (JSON, exchange "driveaway.reservation") ----------

    public void publierReservationConfirmee(Reservation r) {
        publier(RabbitMQConfig.RESERVATION_CONFIRMEE,
                ReservationEvenement.de(RabbitMQConfig.RESERVATION_CONFIRMEE, r));
    }

    public void publierReservationAnnulee(Reservation r) {
        publier(RabbitMQConfig.RESERVATION_ANNULEE,
                ReservationEvenement.de(RabbitMQConfig.RESERVATION_ANNULEE, r));
    }

    public void publierRappel(Reservation r) {
        publier(RabbitMQConfig.RESERVATION_RAPPEL,
                ReservationEvenement.de(RabbitMQConfig.RESERVATION_RAPPEL, r));
    }

    public void publierSurclassement(SurclassementEvenement evenement) {
        publier(RabbitMQConfig.RESERVATION_SURCLASSEE, evenement);
    }

    public void publierOffreAttente(AttenteOffreEvenement evenement) {
        publier(RabbitMQConfig.ATTENTE_OFFRE, evenement);
    }

    public void publierProposition(PropositionEvenement evenement) {
        publier(RabbitMQConfig.ATTENTE_PROPOSITION, evenement);
    }

    public void publierObjet(ObjetEvenement evenement) {
        publier(RabbitMQConfig.OBJET_RETROUVE, evenement);
    }

    public void publierAmende(AmendeEvenement evenement) {
        publier(RabbitMQConfig.AMENDE_RECUE, evenement);
    }

    public void publierAccident(AccidentEvenement evenement) {
        publier(RabbitMQConfig.ACCIDENT_DECLARE, evenement);
    }

    public void publierContratRetard(ContratEnRetardResponse c) {
        publier(RabbitMQConfig.CONTRAT_RETARD,
                ContratRetardEvenement.de(RabbitMQConfig.CONTRAT_RETARD, c));
    }

    public void publierTransfertRequis(TransfertObligatoire t) {
        publier(RabbitMQConfig.FLOTTE_TRANSFERT,
                new TransfertEvenement(RabbitMQConfig.FLOTTE_TRANSFERT, t, LocalDateTime.now()));
    }

    /** Le code OTP part vers le futur notification-service, qui l'enverra au client par SMS ou email. */
    public void publierCodeSignature(Long contratId, String numeroContrat, Long clientId, String code,
                                     LocalDateTime expireA) {
        publier(RabbitMQConfig.CONTRAT_SIGNATURE_CODE, new SignatureEvenement(RabbitMQConfig.CONTRAT_SIGNATURE_CODE,
                contratId, numeroContrat, clientId, code, expireA, null, null, LocalDateTime.now()));
    }

    public void publierContratSigne(Long contratId, String numeroContrat, Long clientId, LocalDateTime signeLe,
                                    String urlVerification) {
        publier(RabbitMQConfig.CONTRAT_SIGNE, new SignatureEvenement(RabbitMQConfig.CONTRAT_SIGNE,
                contratId, numeroContrat, clientId, null, null, signeLe, urlVerification, LocalDateTime.now()));
    }

    /**
     * Sérialise l'événement en JSON et l'envoie sur l'exchange avec la clé de routage donnée.
     * Le JSON est produit ici (et non par un MessageConverter global) pour ne pas changer
     * le format texte de "location.terminee". Comme pour location.terminee, une panne de
     * RabbitMQ est seulement journalisée : elle ne fait jamais échouer l'opération métier.
     */
    private void publier(String cleRoutage, Object evenement) {
        String json;
        try {
            Object payload = enrichirAvecEmailClient(evenement);
            json = objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            log.error("Événement {} impossible à sérialiser : {}", cleRoutage, e.toString());
            return;
        }
        try {
            rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_EVENEMENTS, cleRoutage, json, message -> {
                message.getMessageProperties().setContentType(MessageProperties.CONTENT_TYPE_JSON);
                return message;
            });
            log.info("Événement '{}' publié : {}", cleRoutage, json);
        } catch (AmqpException e) {
            log.warn("RabbitMQ indisponible, événement '{}' non publié : {}", cleRoutage, e.toString());
        }
    }

    private Object enrichirAvecEmailClient(Object evenement) {
        if (userClient == null || evenement == null) {
            return evenement;
        }
        try {
            var node = objectMapper.valueToTree(evenement);
            if (!(node instanceof ObjectNode obj) || obj.hasNonNull("email")) {
                return evenement;
            }
            if (obj.hasNonNull("clientId") && obj.get("clientId").canConvertToLong()) {
                long clientId = obj.get("clientId").asLong();
                Map<String, Object> user = userClient.getUser(clientId);
                if (user != null && user.get("email") != null) {
                    String email = String.valueOf(user.get("email")).trim();
                    if (!email.isBlank()) {
                        obj.put("email", email);
                        obj.put("destinataire", email);
                        return obj;
                    }
                }
            }
        } catch (Exception ignored) {
            // Non bloquant : l'événement est tout de même publié.
        }
        return evenement;
    }
}
