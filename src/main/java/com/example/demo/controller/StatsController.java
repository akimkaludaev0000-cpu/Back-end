package com.example.demo.controller;

import com.example.demo.dto.StatsResponse;
import com.example.demo.service.IncidentQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class StatsController {

    private final IncidentQueryService queryService;

    public StatsController(IncidentQueryService queryService) {
        this.queryService = queryService;
    }

    /** Агрегаты для дашборда. */
    @GetMapping("/stats")
    public StatsResponse stats() {
        return queryService.stats();
    }

    /** Для проверки «сервер жив» (health-check хостинга, пробуждение free-инстанса перед демо). */
    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "ok");
    }
}
