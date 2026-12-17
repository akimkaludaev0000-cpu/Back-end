package com.example.demo.dto;

import com.example.demo.model.Incident;

import java.time.LocalDateTime;
import java.util.List;

/** Карточка заявки для отслеживания: сама заявка + все обращения жителей по ней (старые сверху). */
public record IncidentDetails(Incident incident, List<ReportView> reports) {

    /** Обращение жителя без ссылки на заявку (чтобы JSON не зациклился). */
    public record ReportView(Long id, LocalDateTime createdAt, String comment, String photoUrl) {}
}
