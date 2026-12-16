package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.OptionLocation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OptionLocationRepository extends JpaRepository<OptionLocation, Long> {

    Optional<OptionLocation> findByCode(String code);

    List<OptionLocation> findAllByOrderByCodeAsc();
}
