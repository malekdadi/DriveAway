package tn.driveaway.billing.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record Invoice(long id, String numero, String email, String modele, LocalDateTime date,
                   int jours, BigDecimal prix, BigDecimal total, BigDecimal solde,
                   String emailStatut, BigDecimal caution, String cautionId, long operations,
                   LocalDate depart, LocalDate retour, @JsonIgnore String compteClient,
                   @JsonIgnore String emailCompte, Long reservationId) {
    public Invoice(long id, String numero, String email, String modele, LocalDateTime date,
                   int jours, BigDecimal prix, BigDecimal total, BigDecimal solde,
                   String emailStatut, BigDecimal caution, String cautionId, long operations,
                   LocalDate depart, LocalDate retour, String compteClient, String emailCompte) {
        this(id, numero, email, modele, date, jours, prix, total, solde, emailStatut, caution, cautionId,
                operations, depart, retour, compteClient, emailCompte, null);
    }

    @JsonProperty("copieCompte")
    public boolean copieCompte() {
        return emailCompte != null && !emailCompte.isBlank() && !emailCompte.equalsIgnoreCase(email);
    }
}
