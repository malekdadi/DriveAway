package tn.driveaway.billing.service;

import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import tn.driveaway.billing.client.VehiculeClient;
import tn.driveaway.billing.model.Vehicle;

@Component
public class VehicleCatalogue {
    private static final List<Vehicle> VEHICLES = List.of(
        new Vehicle("clio", "Renault Clio", 145, "clio", null),
        new Vehicle("3008", "Peugeot 3008", 285, "3008", null),
        new Vehicle("golf", "Volkswagen Golf", 215, "golf", null),
        new Vehicle("classe-e", "Mercedes-Benz Classe E", 490, "classe-e", null),
        new Vehicle("x5", "BMW X5", 690, "x5", null),
        new Vehicle("macan", "Porsche Macan", 850, "macan", null),
        new Vehicle("range-rover", "Range Rover Sport", 990, "range-rover", null));

    private final VehiculeClient client;

    VehicleCatalogue(VehiculeClient client) {
        this.client = client;
    }

    public List<Vehicle> localVehicles() {
        return VEHICLES;
    }

    public List<Vehicle> vehicles() {
        return client.list().map(remote -> remote.stream()
            .filter(vehicle -> vehicle != null && vehicle.idVehicule() > 0
                && vehicle.marque() != null && !vehicle.marque().isBlank()
                && vehicle.modele() != null && !vehicle.modele().isBlank())
            .map(this::mapVehicle).toList()).orElse(VEHICLES);
    }

    Vehicle vehicle(String id) {
        return find(VEHICLES, id).or(() -> find(vehicles(), id))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sélectionnez un véhicule du catalogue."));
    }

    Vehicle vehicleWithRate(String id) {
        Vehicle vehicle = vehicle(id);
        if (vehicle.prix() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Aucun tarif journalier configuré pour ce véhicule.");
        }
        return vehicle;
    }

    private static Optional<Vehicle> find(List<Vehicle> catalogue, String id) {
        return catalogue.stream().filter(vehicle -> vehicle.id().equals(id)).findFirst();
    }

    private Vehicle mapVehicle(VehiculeClient.Vehicule remote) {
        String model = remote.modele().strip();
        String name = remote.marque().strip() + " " + model;
        String id = "vehicule-" + remote.idVehicule();
        Optional<Vehicle> known = VEHICLES.stream()
            .filter(local -> matches(local, name, model))
            .findFirst();
        Integer officialPrice = remote.prixJournalier() != null && remote.prixJournalier() > 0
            ? remote.prixJournalier()
            : known.map(Vehicle::prix).orElse(null);
        String displayName = known.map(Vehicle::modele).orElse(name);
        String imageKey = known.map(Vehicle::image).orElse(null);
        return new Vehicle(id, displayName, officialPrice, imageKey, remote.immatriculation());
    }

    private static boolean matches(Vehicle local, String name, String model) {
        if (local.modele().equalsIgnoreCase(name) || local.modele().equalsIgnoreCase(model)) {
            return true;
        }
        String normName = name.toLowerCase(java.util.Locale.ROOT);
        String normModel = model.toLowerCase(java.util.Locale.ROOT);
        return "classe-e".equals(local.id())
            && (normName.contains("e-class") || normModel.equals("e-class") || normName.contains("classe e"));
    }
}
