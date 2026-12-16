package com.example.demo.controller;

import com.example.demo.dto.ReportResult;
import com.example.demo.service.IncidentService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final IncidentService incidentService;

    public ReportController(IncidentService incidentService) {
        this.incidentService = incidentService;
    }

    /**
     * Приём обращения от жителя (веб-форма или Telegram-бот).
     * multipart/form-data: file, lat, lon, [comment], [reporterTelegramId].
     * Ответ: { "incident": {...}, "isDuplicate": true|false }
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ReportResult create(
            @RequestParam("file") MultipartFile file,
            @RequestParam("lat") double lat,
            @RequestParam("lon") double lon,
            @RequestParam(value = "comment", required = false) String comment,
            @RequestParam(value = "reporterTelegramId", required = false) Long reporterTelegramId
    ) {
        return incidentService.submitReport(file, lat, lon, comment, reporterTelegramId);
    }
}
