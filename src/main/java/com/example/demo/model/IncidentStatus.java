package com.example.demo.model;

/** Жизненный цикл заявки. */
public enum IncidentStatus {
    OPEN,         // принята, ждёт службу
    IN_PROGRESS,  // служба взяла в работу
    RESOLVED,     // ИИ подтвердил по фото «после», что проблема устранена
    REJECTED      // отклонена (не городская проблема / спам)
}
