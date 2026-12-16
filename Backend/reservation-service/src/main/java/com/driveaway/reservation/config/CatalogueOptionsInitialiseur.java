package com.driveaway.reservation.config;

import com.driveaway.reservation.model.OptionLocation;
import com.driveaway.reservation.repository.OptionLocationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/** Au premier démarrage (catalogue vide), crée les 4 options de base. Les stocks sont ensuite saisis par agence. */
@Component
public class CatalogueOptionsInitialiseur implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CatalogueOptionsInitialiseur.class);

    private final OptionLocationRepository repository;

    public CatalogueOptionsInitialiseur(OptionLocationRepository repository) {
        this.repository = repository;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (repository.count() > 0) {
            return;
        }
        repository.saveAll(List.of(
                new OptionLocation("GPS", "GPS", "5.00", "50.00", 1, true, false),
                new OptionLocation("SIEGE_BEBE", "Siège bébé", "4.00", "40.00", 3, true, false),
                new OptionLocation("CONDUCTEUR_SUPPLEMENTAIRE", "Conducteur supplémentaire", "8.00", null, 2, false, true),
                new OptionLocation("ASSURANCE_TOUS_RISQUES", "Assurance tous risques", "15.00", null, 1, false, false)));
        log.info("Catalogue des options initialisé (GPS, SIEGE_BEBE, CONDUCTEUR_SUPPLEMENTAIRE, ASSURANCE_TOUS_RISQUES)");
    }
}
