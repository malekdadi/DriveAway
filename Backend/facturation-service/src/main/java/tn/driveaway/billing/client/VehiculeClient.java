package tn.driveaway.billing.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Optional;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

@FeignClient(name = "vehicule-service", path = "/api/vehicules", fallback = VehiculeClientFallback.class)
public interface VehiculeClient {
    @GetMapping
    Optional<List<Vehicule>> list();

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Vehicule(long idVehicule, String marque, String modele, String immatriculation, Integer prixJournalier) {}
}
