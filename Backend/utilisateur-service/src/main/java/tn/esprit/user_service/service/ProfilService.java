package tn.esprit.user_service.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import tn.esprit.user_service.entity.Profil;
import tn.esprit.user_service.entity.User;
import tn.esprit.user_service.repository.ProfilRepository;
import tn.esprit.user_service.repository.UserRepository;

import tn.esprit.user_service.dto.EligibiliteLocationResponse;
import tn.esprit.user_service.dto.RapportControlePermisResponse;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;

import java.time.LocalDate;
import java.util.List;

@Service
public class ProfilService {

    private static final Logger log = LoggerFactory.getLogger(ProfilService.class);
    private static final String NOTIFICATION_QUEUE = "notification.user";

    private final ProfilRepository profilRepository;
    private final UserRepository userRepository;
    private final RabbitTemplate rabbitTemplate;

    public ProfilService(ProfilRepository profilRepository,
                         UserRepository userRepository,
                         RabbitTemplate rabbitTemplate) {
        this.profilRepository = profilRepository;
        this.userRepository = userRepository;
        this.rabbitTemplate = rabbitTemplate;
    }

    // CREATE
    public Profil ajouterProfil(Profil profil) {
        if (profil.getUser() == null || profil.getUser().getIdUser() == null) {
            throw new RuntimeException("user.idUser est obligatoire");
        }

        Long userId = profil.getUser().getIdUser();
        if (profilRepository.existsByUserIdUser(userId)) {
            throw new RuntimeException("Ce user possède déjà un profil");
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("User introuvable"));

        profil.setUser(user);
        return profilRepository.save(profil);
    }

    // READ ALL
    public List<Profil> afficherProfils() {
        return profilRepository.findAll();
    }

    // READ ONE
    public Profil afficherProfil(Long id) {
        return profilRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Profil introuvable"));
    }

    // READ BY USER
    public Profil afficherProfilParUser(Long userId) {
        return profilRepository.findByUserIdUser(userId)
                .orElseThrow(() -> new RuntimeException("Profil introuvable"));
    }

    // UPDATE
    public Profil modifierProfil(Long id, Profil nouveauProfil) {
        Profil profil = afficherProfil(id);

        profil.setNumeroPermis(nouveauProfil.getNumeroPermis());
        profil.setDateObtentionPermis(nouveauProfil.getDateObtentionPermis());
        profil.setDateExpirationPermis(nouveauProfil.getDateExpirationPermis());
        profil.setPaysDelivrance(nouveauProfil.getPaysDelivrance());

        return profilRepository.save(profil);
    }

    // DELETE
    public void supprimerProfil(Long id) {
        Profil profil = afficherProfil(id);
        profilRepository.delete(profil);
    }

    // MÉTIER : VALIDATION DU PERMIS
    public boolean verifierPermis(Long id) {
        Profil profil = afficherProfil(id);

        return profil.getDateExpirationPermis() != null
                && profil.getDateExpirationPermis().isAfter(LocalDate.now());
    }

    // MÉTIER AVANCÉ : VÉRIFICATION KYC DU PROFIL ET DU PERMIS
    public Profil verifierKycProfil(Long id) {
        Profil profil = afficherProfil(id);
        User user = profil.getUser();
        LocalDate today = LocalDate.now();

        String raison = null;

        if (user == null || !"ACTIVE".equalsIgnoreCase(user.getStatut())) {
            raison = "Compte utilisateur inactif ou bloque";
        } else if (profil.getNumeroPermis() == null || profil.getNumeroPermis().isBlank()) {
            raison = "Numero de permis manquant";
        } else if (profil.getPaysDelivrance() == null || profil.getPaysDelivrance().isBlank()) {
            raison = "Pays de delivrance manquant";
        } else if (profil.getDateExpirationPermis() == null || !profil.getDateExpirationPermis().isAfter(today)) {
            raison = "Permis expire ou date d'expiration absente";
        } else if (profil.getDateObtentionPermis() != null && profil.getDateObtentionPermis().isAfter(today)) {
            raison = "Date d'obtention du permis invalide";
        }

        profil.setDateVerification(today);
        if (raison == null) {
            profil.setStatutVerification("VERIFIED");
            profil.setMotifRejet(null);
        } else {
            profil.setStatutVerification("REJECTED");
            profil.setMotifRejet(raison);
        }

        Profil savedProfil = profilRepository.save(profil);

        String eventMessage = String.format(
                "KYC_%s | idProfil=%d | idUser=%d | statut=%s | motif=%s",
                savedProfil.getStatutVerification(),
                savedProfil.getIdProfil(),
                user != null ? user.getIdUser() : null,
                savedProfil.getStatutVerification(),
                savedProfil.getMotifRejet() != null ? savedProfil.getMotifRejet() : "OK"
        );
        safeNotify(eventMessage);

        return savedProfil;
    }

    // MÉTIER AVANCÉ 2 : ÉVALUATION D'ÉLIGIBILITÉ À LA LOCATION ET SCORE DE CONFIANCE
    public tn.esprit.user_service.dto.EligibiliteLocationResponse evaluerEligibiliteLocation(Long userId) {
        Profil profil = afficherProfilParUser(userId);
        User user = profil.getUser();
        LocalDate today = LocalDate.now();

        int score = 0;
        boolean compteActif = user != null && "ACTIVE".equalsIgnoreCase(user.getStatut());
        boolean kycValide = "VERIFIED".equalsIgnoreCase(profil.getStatutVerification());
        boolean permisNonExpire = profil.getDateExpirationPermis() != null
                && profil.getDateExpirationPermis().isAfter(today);
        boolean experienceSuffisante = profil.getDateObtentionPermis() != null
                && !profil.getDateObtentionPermis().plusYears(1).isAfter(today);

        if (compteActif) score += 25;
        if (kycValide) score += 35;
        if (permisNonExpire) score += 25;
        if (experienceSuffisante) score += 15;

        boolean eligible = compteActif && kycValide && permisNonExpire && experienceSuffisante;

        String motif;
        if (eligible) {
            motif = "Client eligible a la location (compte actif, KYC verifie, permis valide et anciennete >= 1 an)";
        } else if (!compteActif) {
            motif = "Non eligible : compte utilisateur bloque ou inactif";
        } else if (!kycValide) {
            motif = "Non eligible : verification KYC non validee (statut actuel : " + profil.getStatutVerification() + ")";
        } else if (!permisNonExpire) {
            motif = "Non eligible : permis de conduire expire ou date manquante";
        } else {
            motif = "Non eligible : anciennete de permis inferieure a 1 an";
        }

        String eventMessage = String.format(
                "ELIGIBILITE_CHECKED | idUser=%d | idProfil=%d | eligible=%s | score=%d | motif=%s",
                user != null ? user.getIdUser() : null,
                profil.getIdProfil(),
                eligible,
                score,
                motif
        );
        safeNotify(eventMessage);

        return new tn.esprit.user_service.dto.EligibiliteLocationResponse(
                user != null ? user.getIdUser() : null,
                profil.getIdProfil(),
                eligible,
                score,
                user != null ? user.getStatut() : null,
                profil.getStatutVerification(),
                profil.getDateExpirationPermis(),
                motif
        );
    }


    // MÉTIER AVANCÉ 3 : CONTRÔLE DES PERMIS EXPIRÉS / PROCHES D'EXPIRATION & ALERTES RABBITMQ
    public RapportControlePermisResponse controlerExpirationPermisEtAlerter(int joursAlerte) {
        int seuil = joursAlerte > 0 ? joursAlerte : 30;
        LocalDate today = LocalDate.now();
        LocalDate dateLimiteAlerte = today.plusDays(seuil);

        List<Profil> profils = profilRepository.findAll();
        List<String> details = new ArrayList<>();

        int expiresSuspendus = 0;
        int expirationProche = 0;
        int valides = 0;

        for (Profil profil : profils) {
            User user = profil.getUser();
            Long userId = user != null ? user.getIdUser() : null;
            LocalDate exp = profil.getDateExpirationPermis();

            if (exp == null || !exp.isAfter(today)) {
                expiresSuspendus++;
                profil.setStatutVerification("REJECTED");
                profil.setMotifRejet("Permis expire (controle automatique du " + today + ")");
                profil.setDateVerification(today);
                profilRepository.save(profil);

                String msg = String.format(
                        "PERMIS_EXPIRE_SUSPENDED | idProfil=%d | idUser=%d | dateExpiration=%s",
                        profil.getIdProfil(), userId, exp
                );
                safeNotify(msg);
                details.add("Profil #" + profil.getIdProfil() + " (User #" + userId + ") : permis expire -> KYC passe a REJECTED");
            } else if (!exp.isAfter(dateLimiteAlerte)) {
                expirationProche++;
                long joursRestants = ChronoUnit.DAYS.between(today, exp);

                String msg = String.format(
                        "PERMIS_EXPIRATION_PROCHE | idProfil=%d | idUser=%d | joursRestants=%d | dateExpiration=%s",
                        profil.getIdProfil(), userId, joursRestants, exp
                );
                safeNotify(msg);
                details.add("Profil #" + profil.getIdProfil() + " (User #" + userId + ") : expire dans " + joursRestants + " jour(s) -> alerte envoyee");
            } else {
                valides++;
            }
        }

        return new RapportControlePermisResponse(
                today,
                seuil,
                profils.size(),
                expiresSuspendus,
                expirationProche,
                valides,
                details
        );
    }

    private void safeNotify(String message) {
        try {
            rabbitTemplate.convertAndSend(NOTIFICATION_QUEUE, message);
        } catch (AmqpException ex) {
            log.warn("RabbitMQ indisponible, notification ignoree [{}] : {}", NOTIFICATION_QUEUE, ex.getMessage());
        }
    }
}