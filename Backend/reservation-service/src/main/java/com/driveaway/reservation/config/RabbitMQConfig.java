package com.driveaway.reservation.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

@Configuration
public class RabbitMQConfig {

    /** Queue écoutée par vehicule-service (VehiculeConsumer) et maintenance-service (LocationConsumer). */
    public static final String LOCATION_TERMINEE_QUEUE = "location.terminee";

    /**
     * Exchange "topic" des événements métier de la réservation (messages JSON).
     * Un consumer peut écouter un seul événement (ex. "contrat.retard") ou tous ("reservation.*").
     */
    public static final String EXCHANGE_EVENEMENTS = "driveaway.reservation";

    public static final String RESERVATION_CONFIRMEE = "reservation.confirmee";
    public static final String RESERVATION_ANNULEE = "reservation.annulee";
    public static final String RESERVATION_RAPPEL = "reservation.rappel";
    /** Véhicule remplacé (même catégorie) ou surclassé (catégorie supérieure) au même prix. */
    public static final String RESERVATION_SURCLASSEE = "reservation.surclassee";
    /** Liste d'attente : une place s'est libérée, offre limitée dans le temps envoyée au client. */
    public static final String ATTENTE_OFFRE = "attente.offre";
    /** Liste d'attente : l'agence propose des voitures semblables au client. */
    public static final String ATTENTE_PROPOSITION = "attente.proposition";
    public static final String CONTRAT_RETARD = "contrat.retard";
    /** Transfert de véhicule urgent entre deux agences (rééquilibrage de la flotte). */
    public static final String FLOTTE_TRANSFERT = "flotte.transfert";
    /** Code OTP à transmettre au client (par SMS / email via un futur notification-service). */
    public static final String CONTRAT_SIGNATURE_CODE = "contrat.signature.code";
    public static final String CONTRAT_SIGNE = "contrat.signe";
    /** Accident déclaré par un client : l'agence est prévenue. */
    public static final String ACCIDENT_DECLARE = "accident.declare";
    /** Amende attribuée au client qui avait la voiture. */
    public static final String AMENDE_RECUE = "amende.recue";
    /** Un objet ressemblant à celui que le client cherche est à l'agence. */
    public static final String OBJET_RETROUVE = "objet.retrouve";

    /** Chaque événement a sa propre queue durable, liée à l'exchange avec la clé de routage du même nom. */
    private static final List<String> EVENEMENTS =
            List.of(RESERVATION_CONFIRMEE, RESERVATION_ANNULEE, RESERVATION_RAPPEL, RESERVATION_SURCLASSEE, ATTENTE_OFFRE,
                    ATTENTE_PROPOSITION, CONTRAT_RETARD,
                    FLOTTE_TRANSFERT, CONTRAT_SIGNATURE_CODE, CONTRAT_SIGNE, ACCIDENT_DECLARE,
                    AMENDE_RECUE, OBJET_RETROUVE);

    @Bean
    public Queue locationTermineeQueue() {
        return new Queue(LOCATION_TERMINEE_QUEUE, true);
    }

    @Bean
    public TopicExchange evenementsExchange() {
        return new TopicExchange(EXCHANGE_EVENEMENTS, true, false);
    }

    @Bean
    public Declarables evenementsQueues(TopicExchange evenementsExchange) {
        List<Declarable> declarables = new ArrayList<>();
        for (String evenement : EVENEMENTS) {
            Queue queue = new Queue(evenement, true);
            Binding binding = BindingBuilder.bind(queue).to(evenementsExchange).with(evenement);
            declarables.add(queue);
            declarables.add(binding);
        }
        return new Declarables(declarables);
    }
}
