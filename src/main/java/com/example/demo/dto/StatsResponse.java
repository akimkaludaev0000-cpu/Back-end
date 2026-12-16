package com.example.demo.dto;

import java.util.Map;

/** Агрегаты для дашборда. */
public record StatsResponse(
        long total,
        Map<String, Long> byStatus,      // все 4 статуса присутствуют, даже если 0
        Map<String, Long> byCategory,
        long rejectedByAi,               // сколько фейковых отписок служб отклонил ИИ
        long totalConfirmations          // сумма подтверждений от жителей
) {}
