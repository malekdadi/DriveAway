package tn.driveaway.billing;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class VehiculeClientFallback implements VehiculeClient {
    @Override
    public Optional<List<Vehicule>> list() {
        return Optional.empty();
    }
}
