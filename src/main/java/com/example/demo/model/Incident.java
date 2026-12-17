package com.example.demo.model;

import com.fasterxml.jackson.annotation.JsonRawValue;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** Городская проблема: одна на точку, жалобы жителей склеиваются через Report. */
@Entity
@Table(name = "incidents", indexes = {
        @Index(name = "idx_incident_status_category", columnList = "status, category")
})
@Getter
@Setter
@NoArgsConstructor
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** pothole | trash | open_manhole | broken_light | damaged_stop | other */
    @Column(nullable = false)
    private String category;

    /** Ответственная служба (Бишкекасфальтсервис, Тазалык, ...) */
    private String department;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IncidentStatus status = IncidentStatus.OPEN;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    /** Приоритет 0–100 */
    private int severityScore;

    /** Сколько жителей сообщили о проблеме (первый автор считается за 1). */
    private int confirmationsCount = 1;

    /** Сколько раз служба прислала «липовое» фото «после» и ИИ его отклонил. */
    private int rejectedAttempts = 0;

    private String beforePhotoUrl;
    private String afterPhotoUrl;

    @Column(length = 1000)
    private String description;

    /** Кто распознал проблему: gemini | yolo | gemini+yolo */
    private String aiSource;

    /**
     * Рамки YOLO на фото «до» (JSON-массив). Во фронт уходит как настоящий массив, а не строка:
     * [{"label":"pothole","confidence":0.87,"box":{"x1":0.12,"y1":0.4,"x2":0.55,"y2":0.81}}]
     */
    @JsonRawValue
    @Column(length = 8000)
    private String yoloDetections;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** Когда служба взяла заявку в работу (статус IN_PROGRESS). null — ещё не брали. */
    private LocalDateTime startedAt;

    /** Когда ИИ подтвердил исправление по фото «после» (статус RESOLVED). */
    private LocalDateTime resolvedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
