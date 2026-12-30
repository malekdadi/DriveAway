package com.driveaway.reservation.client;

import com.driveaway.reservation.exception.ResourceNotFoundException;
import feign.FeignException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Mode dégradé si vehicule-service ne répond pas :
 * - véhicule inexistant (404) : on le signale au client (404) ;
 * - service arrêté / injoignable : getVehicule renvoie null (vérification ignorée)
 *   et les mises à jour de statut / kilométrage sont simplement journalisées.
 */
@Component
public class VehiculeClientFallbackFactory implements FallbackFactory<VehiculeClient> {

    private static final Logger log = LoggerFactory.getLogger(VehiculeClientFallbackFactory.class);

    @Override
    public VehiculeClient create(Throwable cause) {
        return new VehiculeClient() {
            @Override
            public VehiculeDto getVehicule(Long id) {
                if (cause instanceof FeignException.NotFound) {
                    throw new ResourceNotFoundException("Véhicule introuvable : " + id);
                }
                log.warn("vehicule-service indisponible, vérification du véhicule {} ignorée : {}", id, cause.toString());
                return null;
            }

            /** null = liste inconnue (et non "flotte vide") : l'appelant décide quoi faire. */
            @Override
            public List<VehiculeDto> listerVehicules() {
                log.warn("vehicule-service indisponible, liste des véhicules inconnue : {}", cause.toString());
                return null;
            }

            @Override
            public void changerStatut(Long id, String statut) {
                log.warn("vehicule-service indisponible, statut {} non transmis pour le véhicule {} : {}",
                        statut, id, cause.toString());
            }

            @Override
            public void changerKilometrage(Long id, Integer kilometrage) {
                log.warn("vehicule-service indisponible, kilométrage {} non transmis pour le véhicule {} : {}",
                        kilometrage, id, cause.toString());
            }

            @Override
            public void changerLocalisation(Long id, Long idAgence, Long idPointRetrait) {
                log.warn("vehicule-service indisponible, localisation (agence={}, point={}) non transmise pour le véhicule {} : {}",
                        idAgence, idPointRetrait, id, cause.toString());
            }
        };
    }
}
