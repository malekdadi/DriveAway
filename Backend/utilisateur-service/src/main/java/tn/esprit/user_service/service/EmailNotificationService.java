package tn.esprit.user_service.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import tn.esprit.user_service.entity.User;

@Service
public class EmailNotificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationService.class);

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${app.mail.enabled:false}")
    private boolean mailEnabled;

    @Value("${app.mail.from:noreply@driveaway.tn}")
    private String fromAddress;

    @Value("${spring.mail.username:}")
    private String smtpUsername;

    @Value("${spring.mail.password:}")
    private String smtpPassword;

    private boolean isLiveMailReady() {
        boolean credentialsPresent = smtpUsername != null && !smtpUsername.isBlank()
                && !"your-email@gmail.com".equalsIgnoreCase(smtpUsername.trim())
                && smtpPassword != null && !smtpPassword.isBlank()
                && !"your-app-password".equalsIgnoreCase(smtpPassword.trim());
        return mailSender != null && (mailEnabled || credentialsPresent);
    }

    public boolean envoyerEmail(String to, String subject, String body) {
        if (to == null || to.isBlank()) {
            return false;
        }
        if (!isLiveMailReady()) {
            log.info("[MAIL-SIMULATION] To: {} | Subject: {} | Body: {}", to, subject, body);
            return true;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            mailSender.send(message);
            log.info("[MAIL-SENT] Email envoyé avec succès à {}", to);
            return true;
        } catch (Exception e) {
            log.warn("[MAIL-ERROR] Échec envoi email à {} : {}", to, e.getMessage());
            return false;
        }
    }

    public void envoyerEmailBienvenue(User user) {
        String subject = "Bienvenue sur DriveAway, " + user.getPrenom() + " !";
        String body = "Bonjour " + user.getPrenom() + " " + user.getNom() + ",\n\n"
                + "Votre compte DriveAway a été créé avec succès (Statut : " + user.getStatut() + ").\n"
                + "Pensez à compléter votre profil conducteur et vérifier votre permis pour louer un véhicule.\n\n"
                + "L'équipe DriveAway";
        envoyerEmail(user.getEmail(), subject, body);
    }

    public void envoyerAlerteStatutCompte(User user, String raison) {
        String subject = "Mise à jour de votre compte DriveAway : " + user.getStatut();
        String body = "Bonjour " + user.getPrenom() + ",\n\n"
                + "Le statut de votre compte est désormais : " + user.getStatut() + ".\n"
                + "Détail : " + raison + "\n\n"
                + "L'équipe DriveAway";
        envoyerEmail(user.getEmail(), subject, body);
    }

    public boolean envoyerEmailConnexionGoogle(User user) {
        String subject = "Connexion à DriveAway via Google";
        String body = "Bonjour " + user.getPrenom() + " " + user.getNom() + ",\n\n"
                + "Une connexion à votre compte DriveAway via Google vient d'être effectuée avec succès.\n"
                + "Si vous n'êtes pas à l'origine de cette connexion, contactez immédiatement notre support.\n\n"
                + "L'équipe DriveAway";
        return envoyerEmail(user.getEmail(), subject, body);
    }
}
