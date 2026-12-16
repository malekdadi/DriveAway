package tn.esprit.user_service.service;

import org.springframework.stereotype.Service;
import tn.esprit.user_service.dto.ChatbotResponse;
import tn.esprit.user_service.entity.Profil;
import tn.esprit.user_service.entity.User;
import tn.esprit.user_service.repository.ProfilRepository;
import tn.esprit.user_service.repository.UserRepository;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;

@Service
public class UserChatbotService {

    private final UserRepository userRepository;
    private final ProfilRepository profilRepository;

    public UserChatbotService(UserRepository userRepository, ProfilRepository profilRepository) {
        this.userRepository = userRepository;
        this.profilRepository = profilRepository;
    }

    public ChatbotResponse repondre(Long userId, String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) {
            return new ChatbotResponse("EMPTY",
                    "Bonjour ! Posez-moi une question sur votre compte, votre permis de conduire, votre éligibilité de location ou la vérification KYC.");
        }

        String msg = rawMessage.toLowerCase(Locale.ROOT);
        Optional<User> userOpt = (userId != null) ? userRepository.findById(userId) : Optional.empty();
        Optional<Profil> profilOpt = userOpt.flatMap(u -> profilRepository.findByUserIdUser(u.getIdUser()));

        if (msg.contains("permis") || msg.contains("expiration") || msg.contains("kyc")) {
            if (profilOpt.isEmpty()) {
                return new ChatbotResponse("PERMIS_INFO",
                        "Vous n'avez pas encore enregistré de profil conducteur. Ajoutez votre numéro de permis et sa date d'expiration pour activer la vérification KYC.");
            }
            Profil p = profilOpt.get();
            long joursRestants = p.getDateExpirationPermis() != null
                    ? ChronoUnit.DAYS.between(LocalDate.now(), p.getDateExpirationPermis())
                    : -1;
            String etatExpiration = joursRestants < 0
                    ? "votre permis est expiré"
                    : "il reste " + joursRestants + " jours avant expiration";
            return new ChatbotResponse("PERMIS_INFO",
                    "Votre permis (" + p.getNumeroPermis() + ") a le statut KYC : " + p.getStatutVerification()
                            + ", et " + etatExpiration + ".");
        }

        if (msg.contains("statut") || msg.contains("compte") || msg.contains("bloqu")) {
            if (userOpt.isEmpty()) {
                return new ChatbotResponse("COMPTE_INFO",
                        "Précisez votre identifiant utilisateur pour que je vérifie le statut de votre compte DriveAway.");
            }
            User u = userOpt.get();
            return new ChatbotResponse("COMPTE_INFO",
                    "Bonjour " + u.getPrenom() + ", votre compte est actuellement '" + u.getStatut()
                            + "' avec le rôle '" + u.getRole() + "'.");
        }

        if (msg.contains("louer") || msg.contains("eligib") || msg.contains("réserv") || msg.contains("reserv")) {
            if (userOpt.isEmpty() || profilOpt.isEmpty()) {
                return new ChatbotResponse("ELIGIBILITE_INFO",
                        "Pour louer un véhicule sur DriveAway, votre compte doit être ACTIVE et votre permis doit être vérifié et non expiré.");
            }
            User u = userOpt.get();
            Profil p = profilOpt.get();
            boolean eligible = "ACTIVE".equalsIgnoreCase(u.getStatut())
                    && p.getDateExpirationPermis() != null
                    && p.getDateExpirationPermis().isAfter(LocalDate.now());
            return new ChatbotResponse("ELIGIBILITE_INFO",
                    eligible
                            ? "Bonne nouvelle " + u.getPrenom() + " ! Vous êtes éligible à la location de véhicules sur DriveAway."
                            : "Attention : votre compte ou votre permis ne remplit pas encore toutes les conditions de location (statut compte : " + u.getStatut() + ").");
        }

        if (msg.contains("bonjour") || msg.contains("salut") || msg.contains("aide") || msg.contains("help")) {
            return new ChatbotResponse("GREETING",
                    "Bonjour ! Je suis l'assistant DriveAway. Je peux vérifier le statut de votre compte, la validité de votre permis, ou votre éligibilité à la location.");
        }

        return new ChatbotResponse("GENERAL_HELP",
                "Je peux vous aider sur : 1) le statut de votre compte, 2) la vérification et l'expiration de votre permis, 3) votre éligibilité de location. Que souhaitez-vous vérifier ?");
    }
}
