package com.driveaway.reservation.service;

import com.driveaway.reservation.model.CategorieObjet;
import com.driveaway.reservation.model.Contrat;
import com.driveaway.reservation.model.CouleurObjet;
import com.driveaway.reservation.model.ObjetPerdu;
import com.driveaway.reservation.model.ObjetTrouve;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;

import static com.driveaway.reservation.model.CategorieObjet.AUTRE;
import static com.driveaway.reservation.model.CategorieObjet.LUNETTES;
import static com.driveaway.reservation.model.CategorieObjet.TELEPHONE;
import static com.driveaway.reservation.model.CouleurObjet.NOIR;
import static com.driveaway.reservation.model.CouleurObjet.ROUGE;
import static org.assertj.core.api.Assertions.assertThat;

class ComparaisonObjetsTest {

    static final LocalDate DEPART = LocalDate.of(2027, 1, 10);

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "?", value = {
            "Lunettes noires oubliées dans la Clio|LUNETTES|NOIR",
            "SAC à dos gris avec mon ordinateur|SAC|GRIS",
            "porte-monnaie marron|PORTEFEUILLE|MARRON",
            "parapluie noir|AUTRE|NOIR",
            "Clés de ma maison|CLES|?",
            "Lunettes noires dans un étui rouge|LUNETTES|?",
            "mes ray-ban noires|?|NOIR",
            "un verre|?|?"})
    void motsSimplesEtCouleur(String texte, CategorieObjet categorie, CouleurObjet couleur) {
        assertThat(ComparaisonObjets.categorie(texte)).isEqualTo(categorie);
        assertThat(ComparaisonObjets.couleur(texte)).isEqualTo(couleur);
    }

    @Test
    void memeVoiture_memeType_couleurCompatible() {
        ObjetPerdu lunettes = perdu("lunettes noires", LUNETTES, NOIR);
        assertThat(ComparaisonObjets.correspond(lunettes, trouve(1, "ray-ban", LUNETTES, NOIR, 3))).isTrue();
        assertThat(ComparaisonObjets.correspond(lunettes, trouve(1, "ray-ban", LUNETTES, null, 0))).isTrue();
        assertThat(ComparaisonObjets.correspond(lunettes, trouve(2, "ray-ban", LUNETTES, NOIR, 3))).isFalse();
        assertThat(ComparaisonObjets.correspond(lunettes, trouve(1, "lunettes", LUNETTES, ROUGE, 3))).isFalse();
        assertThat(ComparaisonObjets.correspond(lunettes, trouve(1, "iphone", TELEPHONE, NOIR, 3))).isFalse();
        // Trouvé avant que le client prenne la voiture
        assertThat(ComparaisonObjets.correspond(lunettes, trouve(1, "ray-ban", LUNETTES, NOIR, -1))).isFalse();
    }

    @Test
    void typeAutre_ilFautUnMotCommun() {
        ObjetPerdu parapluie = perdu("mon parapluie noir oublié dans le coffre", AUTRE, NOIR);
        assertThat(ComparaisonObjets.correspond(parapluie, trouve(1, "Parapluie", AUTRE, null, 1))).isTrue();
        assertThat(ComparaisonObjets.correspond(parapluie, trouve(1, "gourde noire, coffre", AUTRE, NOIR, 1))).isFalse();
    }

    private static ObjetPerdu perdu(String description, CategorieObjet categorie, CouleurObjet couleur) {
        ObjetPerdu p = new ObjetPerdu();
        Contrat c = new Contrat();
        c.setDateDebutEffective(DEPART);
        p.setContrat(c);
        p.setVehiculeId(1L);
        p.setDescription(description);
        p.setCategorie(categorie);
        p.setCouleur(couleur);
        return p;
    }

    private static ObjetTrouve trouve(long voiture, String description, CategorieObjet categorie, CouleurObjet couleur,
                                      int joursApresDepart) {
        ObjetTrouve t = new ObjetTrouve();
        t.setIdObjetTrouve(9L);
        t.setVehiculeId(voiture);
        t.setDescription(description);
        t.setCategorie(categorie);
        t.setCouleur(couleur);
        t.setDateTrouve(DEPART.plusDays(joursApresDepart));
        return t;
    }
}
