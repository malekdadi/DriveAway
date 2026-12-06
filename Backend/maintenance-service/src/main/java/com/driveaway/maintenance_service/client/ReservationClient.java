package com.driveaway.maintenance_service.client;

import com.driveaway.maintenance_service.dto.ReservationConflitDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(
        name = "reservation-service",
        path = "/api/reservations",
        fallback = ReservationClientFallback.class
)
public interface ReservationClient {
    @GetMapping("/conflits")
    ReservationConflitDTO verifierConflit(@RequestParam("vehiculeId") Long vehiculeId);
}
