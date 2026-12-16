package com.driveaway.reservation.service;

import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.client.VehiculeDto.Categorie;
import com.driveaway.reservation.config.SurclassementProperties;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/** Choix du véhicule de remplacement, sans Spring ni base de données. */
class SurclassementAlgorithmeTest {

    private static final SurclassementProperties PROPS = new SurclassementProperties(
            List.of("Citadine", "Compacte", "Berline", "SUV"), List.of("EN_MAINTENANCE", "HORS_SERVICE"), 3);
    private static final Predicate<VehiculeDto> TOUS_LIBRES = v -> true;

    private static VehiculeDto v(long id, String categorie, String statut, int km) {
        return new VehiculeDto(id, "TU-" + id, "Marque", "Modele", km, statut, new Categorie(id * 10, categorie));
    }

    private static Optional<Long> choisir(VehiculeDto actuel, List<VehiculeDto> flotte,
                                          Predicate<VehiculeDto> libre, boolean departImminent) {
        return SurclassementService.choisirRemplacant(actuel, flotte, PROPS, libre, departImminent)
                .map(VehiculeDto::idVehicule);
    }

    @Test
    void unVehiculeDeLaMemeCategorieEstPrefere() {
        VehiculeDto clio = v(1, "Citadine", "EN_MAINTENANCE", 15000);
        List<VehiculeDto> flotte = List.of(clio, v(2, "SUV", "DISPONIBLE", 1000),
                v(3, "Citadine", "DISPONIBLE", 40000), v(4, "Compacte", "DISPONIBLE", 2000));

        assertThat(choisir(clio, flotte, TOUS_LIBRES, false)).contains(3L);
    }

    @Test
    void sinonLaCategorieSuperieureLaPlusProche() {
        VehiculeDto clio = v(1, "Citadine", "EN_MAINTENANCE", 15000);
        List<VehiculeDto> flotte = List.of(clio, v(2, "SUV", "DISPONIBLE", 1000),
                v(3, "Citadine", "DISPONIBLE", 40000), v(4, "Berline", "DISPONIBLE", 2000));
        Predicate<VehiculeDto> citadineDejaReservee = v -> v.idVehicule() != 3L;

        assertThat(choisir(clio, flotte, citadineDejaReservee, false)).contains(4L); // Berline avant SUV
    }

    @Test
    void jamaisUneCategorieInferieure() {
        VehiculeDto golf = v(1, "Compacte", "EN_MAINTENANCE", 15000);
        List<VehiculeDto> flotte = List.of(golf, v(2, "Citadine", "DISPONIBLE", 1000));

        assertThat(choisir(golf, flotte, TOUS_LIBRES, false)).isEmpty();
    }

    @Test
    void lesVehiculesEnMaintenanceEtLesCategoriesNonClasseesSontEcartes() {
        VehiculeDto clio = v(1, "Citadine", "EN_MAINTENANCE", 15000);
        List<VehiculeDto> flotte = List.of(clio, v(2, "Citadine", "EN_MAINTENANCE", 100),
                v(3, "Utilitaire", "DISPONIBLE", 100), v(4, "SUV", "HORS_SERVICE", 100));

        assertThat(choisir(clio, flotte, TOUS_LIBRES, false)).isEmpty();
    }

    @Test
    void unVehiculeEncoreLoueEstEcarteSiLeDepartEstImminent() {
        VehiculeDto clio = v(1, "Citadine", "EN_MAINTENANCE", 15000);
        List<VehiculeDto> flotte = List.of(clio, v(2, "Citadine", "LOUE", 100), v(3, "Compacte", "DISPONIBLE", 100));

        assertThat(choisir(clio, flotte, TOUS_LIBRES, true)).contains(3L);
        assertThat(choisir(clio, flotte, TOUS_LIBRES, false)).contains(2L); // départ lointain : il sera rendu
    }

    @Test
    void aCategorieEgaleLeMoinsKilometreGagne() {
        VehiculeDto clio = v(1, "Citadine", "EN_MAINTENANCE", 15000);
        List<VehiculeDto> flotte = List.of(clio, v(2, "Citadine", "DISPONIBLE", 50000),
                v(3, "Citadine", "DISPONIBLE", 8000), v(4, "Citadine", "DISPONIBLE", 30000));

        assertThat(choisir(clio, flotte, TOUS_LIBRES, false)).contains(3L);
    }

    @Test
    void leVehiculeActuelNestJamaisPropose() {
        VehiculeDto clio = v(1, "Citadine", "DISPONIBLE", 15000);
        Set<Long> ids = Set.of(1L);

        assertThat(choisir(clio, List.of(clio), v -> ids.contains(v.idVehicule()), false)).isEmpty();
    }
}
