package com.driveaway.agence.dto;

public record CritereScoreDto(
        String critere,
        int points,
        int maxPoints,
        String detail
) {
}
