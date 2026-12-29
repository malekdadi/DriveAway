package com.driveaway.reservation.client;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;

import java.math.BigDecimal;
import java.util.List;

/** Appels vers facturation-service : tarif journalier officiel de chaque véhicule. */
@FeignClient(name = "facturation-service", path = "/api/factures/vehicules",
        fallbackFactory = TarifClient.Fallback.class)
public interface TarifClient {

    /** Un véhicule du catalogue : {@code id} vaut « vehicule-7 », {@code prix} est null sans tarif configuré. */
    record TarifVehicule(String id, BigDecimal prix) {
    }

    @GetMapping
    List<TarifVehicule> listerTarifs();

    /** Service arrêté ou en erreur -> null (tarif non vérifiable). */
    @Component
    class Fallback implements FallbackFactory<TarifClient> {
        private static final Logger log = LoggerFactory.getLogger(TarifClient.class);

        @Override
        public TarifClient create(Throwable cause) {
            return () -> {
                log.warn("facturation-service indisponible, tarifs non vérifiables : {}", cause.toString());
                return null;
            };
        }
    }
}
