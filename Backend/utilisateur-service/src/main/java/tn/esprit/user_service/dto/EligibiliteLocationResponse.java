package tn.esprit.user_service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class EligibiliteLocationResponse {
    private Long idUser;
    private Long idProfil;
    private boolean eligible;
    private int scoreConfiance;
    private String statutCompte;
    private String statutKyc;
    private LocalDate dateExpirationPermis;
    private String motif;
}