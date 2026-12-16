package com.example.demo.controller;

import com.example.demo.repository.StoredFileRepository;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/** Отдаёт фото из БД по тому же адресу, что раньше отдавала папка uploads: GET /uploads/{имя}. */
@RestController
public class FileController {

    private final StoredFileRepository files;

    public FileController(StoredFileRepository files) {
        this.files = files;
    }

    @GetMapping("/uploads/{name:.+}")
    public ResponseEntity<byte[]> get(@PathVariable("name") String name) {
        return files.findById(name)
                .map(f -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(f.getMimeType()))
                        // имена — UUID, содержимое не меняется: браузер и CDN могут кэшировать
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic())
                        .body(f.getData()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
