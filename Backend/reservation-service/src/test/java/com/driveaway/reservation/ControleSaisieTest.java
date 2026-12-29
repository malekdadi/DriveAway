package com.driveaway.reservation;

import com.driveaway.reservation.client.VehiculeClient;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrôle de saisie : chaque mauvaise valeur est refusée (400) avec un message qui dit quoi corriger. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ControleSaisieTest {

    @Autowired
    MockMvc mvc;
    @MockBean
    VehiculeClient vehiculeClient;
    @MockBean
    RabbitTemplate rabbitTemplate;

    @ParameterizedTest(name = "{3}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            // Caution et kilométrage
            "POST | contrats | {'reservationId':1} | caution obligatoire",
            "POST | contrats | {'reservationId':1,'caution':-5} | la caution ne peut pas être négative",
            "PATCH | contrats/1/caution | {'caution':999999999} | caution trop élevée",
            "PATCH | contrats/1/depart | {} | kilométrage au départ obligatoire",
            "PATCH | contrats/1/depart | {'kilometrageDepart':-1} | le kilométrage ne peut pas être négatif",
            "PATCH | contrats/1/retour | {'kilometrageRetour':5000000} | kilométrage trop élevé",
            "POST | contrats/1/signature | {'code':'12ab'} | exactement 6 chiffres",
            // Réservation
            "POST | . | {'clientId':1,'vehiculeId':1,'agenceRetraitId':1,'dateDebut':'2099-01-10','dateFin':'2099-01-05','prixJournalier':100} | La date de fin doit être après la date de début",
            "POST | . | {'clientId':1,'vehiculeId':1,'agenceRetraitId':1,'dateDebut':'2099-01-10','dateFin':'2199-01-12','prixJournalier':100} | un an au maximum",
            "POST | . | {'clientId':1,'vehiculeId':1,'agenceRetraitId':1,'dateDebut':'2020-01-10','dateFin':'2020-01-12','prixJournalier':100} | déjà passée",
            // Conducteur et options
            "PUT | 1/options | {'options':[{'code':'X','conducteurs':[{'nomComplet':'Ali 123','dateNaissance':'1990-01-01'}]}]} | lettres seulement",
            "PUT | 1/options | {'options':[{'code':'X','conducteurs':[{'nomComplet':'Ali','dateNaissance':'2099-01-01'}]}]} | date de naissance invalide",
            "PUT | options/catalogue/GPS2 | {'libelle':' ','prixJournalier':5,'quantiteMax':1} | nom de l'option obligatoire",
            "PUT | options/catalogue/GPS2 | {'libelle':'GPS','prixJournalier':-1,'quantiteMax':1} | le prix ne peut pas être négatif",
            "PUT | options/catalogue/GPS-é | {'libelle':'GPS','prixJournalier':1,'quantiteMax':1} | Code de l'option invalide",
            "PUT | options/stock/1/SIEGE_BEBE | {'quantite':-1} | le stock ne peut pas être négatif",
            // Amende
            "POST | amendes | {'numeroPv':'abc','immatriculation':'TU-1','dateInfraction':'2026-01-01','montant':60} | numéro du PV invalide",
            "POST | amendes | {'numeroPv':'PV-1','immatriculation':'   ','dateInfraction':'2026-01-01','montant':60} | plaque obligatoire",
            "POST | amendes | {'numeroPv':'PV-1','immatriculation':'TU-1','dateInfraction':'2026-01-01','montant':0} | montant doit être > 0",
            "POST | amendes | {'numeroPv':'PV-1','immatriculation':'TU-1','dateInfraction':'0026-01-01','montant':60} | plus de 5 ans",
            // Accident et objet oublié
            "POST | 1/accidents/analyse | {'recit':'12345 !!'} | racontez l'accident avec des mots",
            "POST | 1/objets-perdus | {'description':'???','categorie':'SAC'} | décrivez l'objet avec des mots",
            "POST | objets-trouves | {'vehiculeId':1,'dateTrouve':'2099-01-01','description':'sac','categorie':'SAC'} | pas encore passée"})
    void saisieRefuseeAvecUnMessageClair(String methode, String url, String json, String message) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(methode), "/api/reservations" + (url.equals(".") ? "" : "/" + url))
                        .contentType(MediaType.APPLICATION_JSON).content(json.replace('\'', '"')))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString(message)));
    }
}
