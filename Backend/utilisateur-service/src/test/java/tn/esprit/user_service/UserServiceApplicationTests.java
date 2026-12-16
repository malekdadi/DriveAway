package tn.esprit.user_service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.user_service.entity.Profil;
import tn.esprit.user_service.entity.User;
import tn.esprit.user_service.service.ProfilService;
import tn.esprit.user_service.service.UserService;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "spring.rabbitmq.listener.direct.auto-startup=false"
})
@AutoConfigureMockMvc
@Transactional
class UserServiceApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserService userService;

    @Autowired
    private ProfilService profilService;

    @Test
    void contextLoads() {
    }

    @Test
    void creerUtilisateurEtDetecterDoublon409() throws Exception {
        String body = """
                {
                  "nom": "Hamraoui",
                  "prenom": "Wissal",
                  "email": "test.premerge@esprit.tn",
                  "telephone": "22334455",
                  "adresse": "Tunis",
                  "role": "CLIENT",
                  "keycloakId": "kc-test-123"
                }
                """;

        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());

        // Duplicate email over HTTP must return 409 Conflict (handled by GlobalExceptionHandler)
        mockMvc.perform(post("/api/users")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict());

        // Keycloak ID lookup over HTTP
        mockMvc.perform(get("/api/users/keycloak/kc-test-123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("test.premerge@esprit.tn"));

        // Captcha, domain chatbot & OpenAPI Gateway server "/"
        mockMvc.perform(get("/api/users/captcha/generate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.captchaId").exists());

        mockMvc.perform(post("/api/users/chatbot/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"bonjour\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.intent").value("GREETING"));

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.servers[0].url").value("/"));

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        User duplicate = new User();
        duplicate.setNom("Hamraoui");
        duplicate.setPrenom("Wissal");
        duplicate.setEmail("test.premerge@esprit.tn");
        duplicate.setTelephone("22334455");
        duplicate.setAdresse("Tunis");

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> userService.ajouterUser(duplicate)
        );
        assertEquals(409, ex.getStatusCode().value());
    }

    @Test
    void bloquerUserEtVerifierPermis() {
        User user = new User();
        user.setNom("Ben Ali");
        user.setPrenom("Sami");
        user.setEmail("sami.test@esprit.tn");
        user.setTelephone("98765432");
        user.setAdresse("Ariana");
        User savedUser = userService.ajouterUser(user);

        // bloquerUser takes 1 argument (id)
        User blocked = userService.bloquerUser(savedUser.getIdUser());
        assertEquals("BLOCKED", blocked.getStatut());

        Profil profil = new Profil();
        profil.setUser(savedUser);
        profil.setNumeroPermis("TN-112233");
        profil.setDateObtentionPermis(LocalDate.now().minusYears(3));
        profil.setDateExpirationPermis(LocalDate.now().plusYears(2));
        profil.setPaysDelivrance("Tunisie");
        Profil savedProfil = profilService.ajouterProfil(profil);

        // verifierPermis returns boolean
        boolean permisValide = profilService.verifierPermis(savedProfil.getIdProfil());
        assertTrue(permisValide);
    }

}
