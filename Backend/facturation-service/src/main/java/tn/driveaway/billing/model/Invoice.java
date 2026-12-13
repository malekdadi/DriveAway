package tn.driveaway.billing.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record Invoice(long id, String numero, String email, String modele, LocalDateTime date,
                   int jours, BigDecimal prix, BigDecimal total, BigDecimal solde,
                   String emailStatut, BigDecimal caution, String cautionId, long operations,
                   LocalDate depart, LocalDate retour) {}
