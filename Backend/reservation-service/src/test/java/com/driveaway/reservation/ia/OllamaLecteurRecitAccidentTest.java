package com.driveaway.reservation.ia;

import com.driveaway.reservation.config.IaProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Lecture du récit d'accident par l'IA locale, simulée. */
class OllamaLecteurRecitAccidentTest {

    final OllamaClient ia = mock(OllamaClient.class);

    private RecitLu lire(boolean active) {
        return new OllamaLecteurRecitAccident(new IaProperties(active, "x", 5000, false), ia).lire("hier à Sousse");
    }

    @Test
    void extraitsRecopies() {
        when(ia.demander(any(), contains("hier à Sousse"), any(), any(), anyInt()))
                .thenReturn("{\"quand\":\"hier\",\"lieu\":\"Sousse\",\"degats\":[\"phare cassé\"]}");
        assertThat(lire(true)).isEqualTo(new RecitLu("hier", "Sousse", List.of("phare cassé")));
    }

    @Test
    void iaArreteeDesactiveeOuReponseInutilisable_analyseImpossible() {
        assertThatThrownBy(() -> lire(false)).isInstanceOf(AnalyseImpossibleException.class);
        when(ia.demander(any(), any(), any(), any(), anyInt())).thenReturn("pas du json");
        assertThatThrownBy(() -> lire(true)).isInstanceOf(AnalyseImpossibleException.class);
        when(ia.demander(any(), any(), any(), any(), anyInt()))
                .thenThrow(new OllamaClient.IaLocaleIndisponibleException("arrêtée", null));
        assertThatThrownBy(() -> lire(true)).isInstanceOf(AnalyseImpossibleException.class);
    }
}
