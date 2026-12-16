package com.example.demo.dto;

import com.example.demo.model.Incident;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Итог приёма обращения: заявка (новая или существующая) и флаг «это дубль». */
public record ReportResult(
        Incident incident,
        @JsonProperty("isDuplicate") boolean isDuplicate
) {}
