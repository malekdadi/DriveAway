package tn.driveaway.billing.client;

import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class ReservationClientFallback implements ReservationClient {
    @Override
    public Optional<ReservationSummary> findById(long id) {
        return Optional.empty();
    }
}
