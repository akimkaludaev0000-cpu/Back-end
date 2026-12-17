package com.example.demo.controller;

import com.example.demo.dto.VerificationOutcome;
import com.example.demo.dto.IncidentDetails;
import com.example.demo.model.Incident;
import com.example.demo.service.IncidentQueryService;
import com.example.demo.service.IncidentService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/incidents")
public class IncidentController {

    private final IncidentService incidentService;
    private final IncidentQueryService queryService;

    public IncidentController(IncidentService incidentService, IncidentQueryService queryService) {
        this.incidentService = incidentService;
        this.queryService = queryService;
    }

    /** Список для карты: GET /api/incidents?status=OPEN&category=pothole (оба фильтра необязательны). */
    @GetMapping
    public List<Incident> list(
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "category", required = false) String category
    ) {
        return queryService.list(status, category);
    }

    /** Карточка заявки для отслеживания: заявка + история обращений жителей. */
    @GetMapping("/{id}")
    public IncidentDetails details(@PathVariable("id") Long id) {
        return queryService.details(id);
    }

    /** Служба взяла заявку в работу: OPEN -> IN_PROGRESS. */
    @PostMapping("/{id}/start")
    public Incident start(@PathVariable("id") Long id) {
        return incidentService.startWork(id);
    }

    /**
     * Закрытие заявки службой: multipart/form-data с полем file (фото «после»).
     * Ответ: { "verified", "sameLocation", "reason", "incident" }.
     */
    @PostMapping(value = "/{id}/verify", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public VerificationOutcome verify(@PathVariable("id") Long id, @RequestParam("file") MultipartFile file) {
        return incidentService.verifyResolution(id, file);
    }
}
