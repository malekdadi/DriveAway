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

import java.util.Map;

/** Appels vers utilisateur-service : sert seulement à vérifier que le client existe. */
@FeignClient(name = "utilisateur-service", path = "/api/users",
        fallbackFactory = UserClient.Fallback.class)
public interface UserClient {

    @GetMapping("/{id}")
    Map<String, Object> getUser(@PathVariable("id") Long id);

    /** 404 -> client introuvable ; service arrêté -> null (vérification ignorée). */
    @Component
    class Fallback implements FallbackFactory<UserClient> {
        private static final Logger log = LoggerFactory.getLogger(UserClient.class);

        @Override
        public UserClient create(Throwable cause) {
            return id -> {
                if (cause instanceof FeignException.NotFound) {
                    throw new ResourceNotFoundException("Client introuvable : " + id);
                }
                log.warn("utilisateur-service indisponible, vérification du client {} ignorée : {}", id, cause.toString());
                return null;
            };
        }
    }
}
