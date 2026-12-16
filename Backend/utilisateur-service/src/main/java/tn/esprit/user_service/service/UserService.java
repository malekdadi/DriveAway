package tn.esprit.user_service.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tn.esprit.user_service.entity.User;
import tn.esprit.user_service.repository.UserRepository;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    private static final String NOTIFICATION_QUEUE = "notification.user";

    private final UserRepository userRepository;
    private final RabbitTemplate rabbitTemplate;
    private final EmailNotificationService emailNotificationService;

    public UserService(UserRepository userRepository,
                       RabbitTemplate rabbitTemplate,
                       EmailNotificationService emailNotificationService) {
        this.userRepository = userRepository;
        this.rabbitTemplate = rabbitTemplate;
        this.emailNotificationService = emailNotificationService;
    }

    // CREATE
    public User ajouterUser(User user) {
        if (userRepository.existsByEmail(user.getEmail())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email déjà utilisé");
        }

        user.setDateInscription(LocalDateTime.now());
        user.setStatut("ACTIVE");
        if (user.getRole() == null || user.getRole().isBlank()) {
            user.setRole("CLIENT");
        }

        User savedUser = userRepository.save(user);

        String eventMessage = String.format(
                "USER_CREATED | idUser=%d | nom=%s | prenom=%s | email=%s | statut=%s | role=%s",
                savedUser.getIdUser(),
                savedUser.getNom(),
                savedUser.getPrenom(),
                savedUser.getEmail(),
                savedUser.getStatut(),
                savedUser.getRole()
        );
        safeNotify(eventMessage);
        emailNotificationService.envoyerEmailBienvenue(savedUser);

        return savedUser;
    }

    // READ ALL
    public List<User> afficherUsers() {
        return userRepository.findAll();
    }

    // READ ONE
    public User afficherUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User introuvable"));
    }

    // READ BY KEYCLOAK ID
    public User afficherUserParKeycloakId(String keycloakId) {
        return userRepository.findByKeycloakId(keycloakId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Utilisateur introuvable pour keycloakId : " + keycloakId));
    }

    // UPDATE
    public User modifierUser(Long id, User nouveauUser) {
        User user = afficherUser(id);

        if (nouveauUser.getEmail() != null
                && !nouveauUser.getEmail().equalsIgnoreCase(user.getEmail())
                && userRepository.existsByEmail(nouveauUser.getEmail())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email déjà utilisé");
        }

        user.setNom(nouveauUser.getNom());
        user.setPrenom(nouveauUser.getPrenom());
        user.setEmail(nouveauUser.getEmail());
        user.setTelephone(nouveauUser.getTelephone());
        user.setAdresse(nouveauUser.getAdresse());
        if (nouveauUser.getRole() != null && !nouveauUser.getRole().isBlank()) {
            user.setRole(nouveauUser.getRole());
        }
        if (nouveauUser.getKeycloakId() != null) {
            user.setKeycloakId(nouveauUser.getKeycloakId());
        }

        return userRepository.save(user);
    }

    // DELETE
    public void supprimerUser(Long id) {
        User user = afficherUser(id);
        userRepository.delete(user);
    }

    // MÉTIER SIMPLE : BLOCK USER
    public User bloquerUser(Long id) {
        User user = afficherUser(id);
        user.setStatut("BLOCKED");

        User updatedUser = userRepository.save(user);
        safeNotify(String.format("USER_BLOCKED | idUser=%d | email=%s", updatedUser.getIdUser(), updatedUser.getEmail()));
        emailNotificationService.envoyerAlerteStatutCompte(updatedUser, "Votre compte a été bloqué.");
        return updatedUser;
    }

    // MÉTIER SIMPLE : ACTIVATE USER
    public User activerUser(Long id) {
        User user = afficherUser(id);
        user.setStatut("ACTIVE");

        User updatedUser = userRepository.save(user);
        safeNotify(String.format("USER_ACTIVATED | idUser=%d | email=%s", updatedUser.getIdUser(), updatedUser.getEmail()));
        emailNotificationService.envoyerAlerteStatutCompte(updatedUser, "Votre compte est actif.");
        return updatedUser;
    }

    private void safeNotify(String message) {
        try {
            rabbitTemplate.convertAndSend(NOTIFICATION_QUEUE, message);
        } catch (AmqpException ex) {
            log.warn("RabbitMQ indisponible, notification ignoree [{}] : {}", NOTIFICATION_QUEUE, ex.getMessage());
        }
    }

    // SEARCH BY NOM
    public List<User> rechercherParNom(String nom) {
        return userRepository.findByNomContainingIgnoreCase(nom);
    }

    // SEARCH BY EMAIL
    public List<User> rechercherParEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .map(List::of)
                .orElseGet(List::of);
    }
}
