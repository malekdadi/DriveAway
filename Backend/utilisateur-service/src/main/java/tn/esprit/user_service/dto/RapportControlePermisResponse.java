package tn.esprit.user_service.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RapportControlePermisResponse {
    private LocalDate dateControle;
    private int seuilJoursAlerte;
    private int totalProfilsAnalyses;
    private int totalPermisExpiresSuspendus;
    private int totalPermisExpirationProche;
    private int totalPermisValides;
    private List<String> detailsActions;
}