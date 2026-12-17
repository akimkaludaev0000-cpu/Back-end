package com.example.demo.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** Одно обращение жителя (фото + комментарий). Много Report -> один Incident. */
@Entity
@Table(name = "reports")
@Getter
@Setter
@NoArgsConstructor
public class




Report {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id")
    private Incident incident;

    /** null, если обращение пришло с веб-формы, а не из Telegram. */
    private Long reporterTelegramId;

    private String photoUrl;

    // имя колонки задано явно, чтобы не конфликтовать с ключевым словом SQL COMMENT
    @Column(name = "comment_text", length = 1000)
    private String comment;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}
