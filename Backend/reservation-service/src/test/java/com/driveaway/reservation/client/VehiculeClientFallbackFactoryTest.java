package com.driveaway.reservation.client;

import com.driveaway.reservation.exception.ResourceNotFoundException;
import feign.FeignException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VehiculeClientFallbackFactoryTest {

    private final VehiculeClientFallbackFactory factory = new VehiculeClientFallbackFactory();

    @Test
    void vehiculeInexistantDonne404() {
        VehiculeClient fallback = factory.create(erreur(404));
        assertThatThrownBy(() -> fallback.getVehicule(99L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void serviceArreteDonneModeDegrade() {
        VehiculeClient fallback = factory.create(erreur(503));
        assertThat(fallback.getVehicule(1L)).isNull();
        fallback.changerStatut(1L, VehiculeClient.STATUT_LOUE); // ne lève rien
    }

    private static FeignException erreur(int status) {
        Request request = Request.create(Request.HttpMethod.GET, "/api/vehicules/1", Map.of(), null,
                StandardCharsets.UTF_8, null);
        Response response = Response.builder().status(status).reason("x").request(request).headers(Map.of()).build();
        return FeignException.errorStatus("VehiculeClient#getVehicule", response);
    }
}
