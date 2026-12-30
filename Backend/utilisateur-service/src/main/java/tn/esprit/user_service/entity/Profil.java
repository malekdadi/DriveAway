package tn.esprit.user_service.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.time.LocalDate;


@Entity
@Table(name = "profils")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Profil {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long idProfil;

    @OneToOne
    @JoinColumn(name = "user_id", unique = true)
    private User user;

    @NotBlank(message = "Le numero de permis est obligatoire")
    @Size(min = 4, max = 60, message = "Le numéro de permis doit contenir entre 4 et 60 caractères")
    @Pattern(regexp = "^(?=.*\\p{N})[\\p{L}\\p{M}\\p{N} ./-]{4,60}$",
            message = "Le numéro de permis doit contenir au moins un chiffre")
    private String numeroPermis;

    private LocalDate dateObtentionPermis;
    private LocalDate dateExpirationPermis;
    @Pattern(regexp = "^$|^[\\p{L}\\p{M}][\\p{L}\\p{M}\\s'’\\-]{1,79}$",
            message = "Le pays de délivrance ne doit contenir que des lettres")
    private String paysDelivrance;
    private String statutVerification = "PENDING"; // PENDING, VERIFIED, REJECTED
    private String motifRejet;
    private LocalDate dateVerification;
}