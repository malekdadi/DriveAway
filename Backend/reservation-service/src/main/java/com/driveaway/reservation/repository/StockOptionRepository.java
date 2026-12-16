package com.driveaway.reservation.repository;

import com.driveaway.reservation.model.StockOption;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface StockOptionRepository extends JpaRepository<StockOption, Long> {

    Optional<StockOption> findByOptionIdOptionAndAgenceId(Long optionId, Long agenceId);

    /**
     * Même recherche, mais en verrouillant la ligne de stock jusqu'à la fin de la transaction :
     * deux clients qui prennent le dernier siège bébé en même temps passent l'un après l'autre.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from StockOption s where s.option.idOption = :optionId and s.agenceId = :agenceId")
    Optional<StockOption> verrouiller(@Param("optionId") Long optionId, @Param("agenceId") Long agenceId);
}
