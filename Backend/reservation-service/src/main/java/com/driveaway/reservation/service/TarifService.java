package com.driveaway.reservation.service;

import com.driveaway.reservation.client.TarifClient;
import com.driveaway.reservation.client.TarifClient.TarifVehicule;
import com.driveaway.reservation.exception.BadRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Le prix par jour est décidé par le serveur (catalogue de facturation-service), jamais par le navigateur. */
@Service
public class TarifService {

    private static final Logger log = LoggerFactory.getLogger(TarifService.class);
    private static final String PREFIXE = "vehicule-";

    private final TarifClient tarifClient;

    public TarifService(TarifClient tarifClient) {
        this.tarifClient = tarifClient;
    }

    /**
     * Tarifs officiels : id du véhicule -> prix par jour, null si le véhicule n'a pas de tarif.
     * Vide si facturation-service est arrêté.
     */
    public Map<Long, BigDecimal> catalogue() {
        List<TarifVehicule> tarifs = tarifClient.listerTarifs();
        Map<Long, BigDecimal> catalogue = new HashMap<>();
        if (tarifs != null) {
            for (TarifVehicule t : tarifs) {
                // Les ids sans numéro (« clio ») viennent du catalogue de secours de facturation-service
                if (t.id() != null && t.id().matches(PREFIXE + "\\d{1,18}")) {
                    boolean valide = t.prix() != null && t.prix().signum() > 0;
                    catalogue.put(Long.valueOf(t.id().substring(PREFIXE.length())), valide ? t.prix() : null);
                }
            }
        }
        return catalogue;
    }

    /**
     * Prix par jour à appliquer : le tarif officiel remplace le prix envoyé.
     * Tarif non vérifiable (service arrêté, véhicule absent du catalogue) : le prix envoyé est gardé (mode
     * dégradé, comme pour les autres services) et l'écart possible est signalé dans les logs.
     */
    public BigDecimal prixJournalier(Long vehiculeId, BigDecimal prixEnvoye) {
        Map<Long, BigDecimal> catalogue = catalogue();
        if (!catalogue.containsKey(vehiculeId)) {
            log.warn("Tarif du véhicule {} non vérifié : prix envoyé conservé ({} DT/jour)", vehiculeId, prixEnvoye);
            return prixEnvoye;
        }
        BigDecimal tarif = catalogue.get(vehiculeId);
        if (tarif == null) {
            throw new BadRequestException("Aucun tarif journalier configuré pour le véhicule " + vehiculeId);
        }
        if (tarif.compareTo(prixEnvoye) != 0) {
            log.warn("Véhicule {} : prix envoyé {} DT/jour remplacé par le tarif officiel {} DT/jour",
                    vehiculeId, prixEnvoye, tarif);
        }
        return tarif;
    }
}
