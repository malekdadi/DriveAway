package com.driveaway.maintenance_service.repository;
import com.driveaway.maintenance_service.domain.Quote;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface QuoteRepository extends JpaRepository<Quote, Long> {
    List<Quote> findByInterventionId(Long interventionId);
}
