package com.example.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * Фото, хранящееся прямо в БД. Зачем: на бесплатном Render файловая система временная,
 * файлы из ./uploads пропадают при каждом перезапуске, а фото «до» нужно для проверки через несколько дней.
 * Имя — UUID + расширение; по нему же отдаётся файл (GET /uploads/{name}).
 */
@Entity
@Table(name = "stored_files")
@Getter
@Setter
@NoArgsConstructor
public class StoredFile {

    @Id
    @Column(length = 100)
    private String name;

    @Column(nullable = false, length = 50)
    private String mimeType;

    // VARBINARY -> bytea в PostgreSQL (не «large object», с которым нужны транзакции), varbinary в H2
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(nullable = false, length = 20_000_000)
    private byte[] data;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public StoredFile(String name, String mimeType, byte[] data) {
        this.name = name;
        this.mimeType = mimeType;
        this.data = data;
    }
}
