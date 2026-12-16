package com.example.demo.dto;

import com.example.demo.model.Incident;

/** Итог проверки фото «после»: verified = то же место И проблема устранена. */
public record VerificationOutcome(
        boolean verified,
        boolean sameLocation,
        String reason,
        Incident incident
) {}
