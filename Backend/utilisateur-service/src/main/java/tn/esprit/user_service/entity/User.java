package tn.esprit.user_service.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long idUser;

    @NotBlank(message = "Le nom est obligatoire")
    @Size(min = 2, max = 100, message = "Le nom doit contenir entre 2 et 100 caractères")
    @Pattern(regexp = "^[\\p{L}\\p{M}][\\p{L}\\p{M}\\s'’\\-]{1,99}$",
            message = "Le nom ne doit contenir que des lettres (pas de chiffres)")
    private String nom;

    @NotBlank(message = "Le prenom est obligatoire")
    @Size(min = 2, max = 100, message = "Le prénom doit contenir entre 2 et 100 caractères")
    @Pattern(regexp = "^[\\p{L}\\p{M}][\\p{L}\\p{M}\\s'’\\-]{1,99}$",
            message = "Le prénom ne doit contenir que des lettres (pas de chiffres)")
    private String prenom;

    @NotBlank(message = "L'email est obligatoire")
    @Email(message = "Format d'email invalide")
    @Column(unique = true, nullable = false)
    private String email;

    @Pattern(regexp = "^$|^\\+?[0-9\\s\\-()]{8,25}$", message = "Format de téléphone invalide")
    private String telephone;
    private String adresse;

    private LocalDateTime dateInscription;

    private String statut;

    // Optional fields prepared for Keycloak / role integration
    @Column(name = "keycloak_id")
    private String keycloakId;

    @Column(name = "role")
    private String role = "CLIENT";
}