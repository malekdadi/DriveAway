package tn.driveaway.billing.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "reservation-service", path = "/api/reservations", fallback = ReservationClientFallback.class)
public interface ReservationClient {
    @GetMapping("/{id}")
    Optional<ReservationSummary> findById(@PathVariable("id") long id);

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReservationSummary(
            Long idReservation,
            Long clientId,
            Long vehiculeId,
            LocalDate dateDebut,
            LocalDate dateFin,
            BigDecimal prixJournalier,
            BigDecimal montantEstime,
            BigDecimal fraisAllerSimple,
            BigDecimal montantOptions,
            String statut
    ) {}
}
