package com.example.demo.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Ответ Gemini на «что на фото». */
public record CvAnalysisResult(
        // имя поля задано явно: у record-компонента isValidIssue Jackson может
        // принять геттер isValidIssue() за свойство "validIssue" и не найти поле в JSON
        @JsonProperty("isValidIssue") boolean isValidIssue,
        String category,
        double confidence,
        int severityBase,
        String department,
        String shortDescription
) {}
