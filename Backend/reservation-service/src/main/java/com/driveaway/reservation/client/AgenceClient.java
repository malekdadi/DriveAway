package com.driveaway.reservation.client;

import com.driveaway.reservation.exception.ResourceNotFoundException;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;
import java.util.Map;

/** Appels vers agence-service : sert à vérifier que les agences de retrait / retour existent. */
@FeignClient(name = "agence-service", path = "/api/agences",
        fallbackFactory = AgenceClient.Fallback.class)
public interface AgenceClient {

    @GetMapping("/{id}")
    Map<String, Object> getAgence(@PathVariable("id") Long id);

    /** Toutes les agences (assistant de réservation : « à Tunis » -> id de l'agence). */
    @GetMapping
    List<Map<String, Object>> listerAgences();

    /** 404 -> agence introuvable ; service arrêté -> null (vérification ignorée). */
    @Component
    class Fallback implements FallbackFactory<AgenceClient> {
        private static final Logger log = LoggerFactory.getLogger(AgenceClient.class);

        @Override
        public AgenceClient create(Throwable cause) {
            return new AgenceClient() {
                @Override
                public Map<String, Object> getAgence(Long id) {
                    if (cause instanceof FeignException.NotFound) {
                        throw new ResourceNotFoundException("Agence introuvable : " + id);
                    }
                    log.warn("agence-service indisponible, vérification de l'agence {} ignorée : {}", id, cause.toString());
                    return null;
                }

                @Override
                public List<Map<String, Object>> listerAgences() {
                    log.warn("agence-service indisponible, liste des agences non disponible : {}", cause.toString());
                    return null;
                }
            };
        }
    }
}
