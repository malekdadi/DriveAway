package com.driveaway.reservation;

import com.driveaway.reservation.client.TarifClient;
import com.driveaway.reservation.client.VehiculeClient;
import com.driveaway.reservation.client.VehiculeDto;
import com.driveaway.reservation.client.VehiculeDto.Categorie;
import com.driveaway.reservation.config.GeminiProperties;
import com.driveaway.reservation.dto.recommandation.RecommandationRequest;
import com.driveaway.reservation.dto.recommandation.RecommandationTopResponse;
import com.driveaway.reservation.ia.GeminiClient;
import com.driveaway.reservation.model.Reservation;
import com.driveaway.reservation.model.StatutReservation;
import com.driveaway.reservation.repository.ReservationRepository;
import com.driveaway.reservation.service.RecommandationService;
import com.driveaway.reservation.service.TarifService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "driveaway.ia.gemini.cle=")
@ActiveProfiles("test")
@AutoConfigureMockMvc
class RecommandationIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ReservationRepository reservationRepository;

    @Autowired
    private TarifService tarifService;

    @MockBean
    private VehiculeClient vehiculeClient;

    @MockBean
    private TarifClient tarifClient;

    private List<VehiculeDto> sampleFleet() {
        return List.of(
                new VehiculeDto(11L, "180-TU-11", "Renault", "Clio", 20000, "DISPONIBLE",
                        new Categorie(1L, "Citadine"), 2023, 145, List.of()),
                new VehiculeDto(12L, "220-TU-12", "Peugeot", "3008", 15000, "DISPONIBLE",
                        new Categorie(2L, "SUV"), 2024, 285, List.of()),
                new VehiculeDto(13L, "230-TU-13", "BMW", "X5", 8000, "DISPONIBLE",
                        new Categorie(2L, "SUV"), 2025, 690, List.of()),
                new VehiculeDto(14L, "240-TU-14", "Porsche", "Macan", 4000, "DISPONIBLE",
                        new Categorie(2L, "SUV"), 2025, 850, List.of())
        );
    }

    @Test
    void recommendsTop3FromHistoryAndChoicesWithDeterministicFallbackWhenKeyBlank() throws Exception {
        when(vehiculeClient.listerVehicules()).thenReturn(sampleFleet());
        when(tarifClient.listerTarifs()).thenReturn(List.of());

        Reservation past = new Reservation();
        past.setClientId(88L);
        past.setVehiculeId(13L);
        past.setAgenceRetraitId(1L);
        past.setAgenceRetourId(1L);
        past.setDateDebut(LocalDate.now().plusDays(1));
        past.setDateFin(LocalDate.now().plusDays(3));
        past.setStatut(StatutReservation.CONFIRMEE);
        past.setPrixJournalier(BigDecimal.valueOf(690));
        past.setMontantEstime(BigDecimal.valueOf(1380));
        reservationRepository.save(past);

        mvc.perform(post("/api/reservations/recommandations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "clientId": 88,
                                  "categoriesPreferees": ["SUV"],
                                  "marquesPreferees": ["BMW"],
                                  "recherches": ["Macan"],
                                  "vehiculesConsultes": [14]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.utiliseIa").value(false))
                .andExpect(jsonPath("$.totalReservationsAnalysees").value(1))
                .andExpect(jsonPath("$.top3.length()").value(3))
                .andExpect(jsonPath("$.top3[0].idVehicule").value(13))
                .andExpect(jsonPath("$.top3[0].prixJournalier").value(690));
    }

    @Test
    void callsGeminiInteractionsAndReturnsRankedTop3Reasons() throws Exception {
        when(vehiculeClient.listerVehicules()).thenReturn(sampleFleet());
        when(tarifClient.listerTarifs()).thenReturn(List.of());

        AtomicReference<String> pathAndKey = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1beta/interactions", exchange -> {
            pathAndKey.set(exchange.getRequestURI().getPath() + "|" + exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            String geminiJson = """
                    {
                      "resumeProfil": "Client fidèle aux SUV haut de gamme.",
                      "recommandations": [
                        {"idVehicule": 13, "score": 97, "raison": "Déjà réservé et correspond à votre goût SUV."},
                        {"idVehicule": 14, "score": 93, "raison": "SUV prestige consulté récemment."},
                        {"idVehicule": 12, "score": 85, "raison": "SUV polyvalent au tarif avantageux."}
                      ]
                    }
                    """;
            byte[] body = new ObjectMapper().writeValueAsBytes(Map.of(
                    "status", "completed",
                    "steps", List.of(Map.of(
                            "type", "model_output",
                            "content", List.of(Map.of("type", "text", "text", geminiJson))
                    ))
            ));
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            GeminiProperties props = new GeminiProperties(
                    "http://127.0.0.1:" + server.getAddress().getPort(),
                    "gemini-test-key",
                    "gemini-3.5-flash-lite",
                    5
            );
            RecommandationService service = new RecommandationService(
                    reservationRepository,
                    vehiculeClient,
                    tarifService,
                    props,
                    new GeminiClient(props)
            );
            RecommandationTopResponse out = service.recommanderTop3(new RecommandationRequest(
                    null, List.of("SUV"), List.of("BMW"), List.of(), List.of(14L), 900));

            assertThat(pathAndKey.get()).isEqualTo("/v1beta/interactions|gemini-test-key");
            assertThat(out.utiliseIa()).isTrue();
            assertThat(out.modeleIa()).isEqualTo("gemini-3.5-flash-lite");
            assertThat(out.resumeProfil()).contains("SUV");
            assertThat(out.top3()).hasSize(3);
            assertThat(out.top3().get(0).idVehicule()).isEqualTo(13L);
            assertThat(out.top3().get(0).score()).isEqualTo(97);
        } finally {
            server.stop(0);
        }
    }
}
