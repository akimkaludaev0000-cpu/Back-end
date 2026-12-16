package com.example.demo.service;

import com.example.demo.dto.YoloDetection;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.BufferingClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Своя обученная модель YOLO11n (детектор ям), развёрнута на Hugging Face Space.
 * Работает В ДОПОЛНЕНИЕ к Gemini: рисует рамки на фото и подстраховывает, если Gemini недоступен.
 * Любая ошибка YOLO не ломает приём заявки — просто возвращается пустой список.
 */
@Slf4j
@Service
public class YoloService {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private final double minConfidence;

    public YoloService(
            @Value("${yolo.url:}") String url,
            @Value("${yolo.min-confidence:0.5}") double minConfidence,
            ObjectMapper objectMapper
    ) {
        this.objectMapper = objectMapper;
        this.minConfidence = minConfidence;
        this.enabled = url != null && !url.isBlank();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        // Space на бесплатном CPU отвечает за 1–3 с; дольше ждать нет смысла — есть Gemini
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.restClient = RestClient.builder()
                .baseUrl(enabled ? url.replaceAll("/+$", "") : "http://localhost")
                // Буферизация: шлём фото целиком с Content-Length, а не кусками (chunked) —
                // так надёжнее через прокси Hugging Face
                .requestFactory(new BufferingClientHttpRequestFactory(factory))
                .build();
        if (!enabled) {
            log.info("YOLO_URL не задан — детектор ям выключен, работает только Gemini");
        }
    }

    /** Запускаем параллельно с Gemini, чтобы не складывать задержки. */
    public CompletableFuture<List<YoloDetection>> detectAsync(byte[] imageBytes, String mimeType) {
        if (!enabled) {
            return CompletableFuture.completedFuture(List.of());
        }
        return CompletableFuture.supplyAsync(() -> detect(imageBytes, mimeType));
    }

    public List<YoloDetection> detect(byte[] imageBytes, String mimeType) {
        if (!enabled) {
            return List.of();
        }
        try {
            String ext = mimeType != null && mimeType.contains("png") ? "png"
                    : mimeType != null && mimeType.contains("webp") ? "webp" : "jpg";
            var form = new LinkedMultiValueMap<String, Object>();
            form.add("file", new ByteArrayResource(imageBytes) {
                @Override
                public String getFilename() {
                    return "photo." + ext;
                }
            });
            String raw = restClient.post()
                    .uri("/detect")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form)
                    .retrieve()
                    .body(String.class);
            YoloDetection.Response resp = objectMapper.readValue(raw, YoloDetection.Response.class);
            return resp.detections() == null ? List.of() : resp.detections();
        } catch (Exception e) {
            log.warn("YOLO не ответил ({}), продолжаем без него", e.getMessage());
            return List.of();
        }
    }

    /** Уверенно ли YOLO нашёл яму (лучшая рамка не ниже порога). */
    public boolean hasConfidentPothole(List<YoloDetection> detections) {
        return detections.stream()
                .anyMatch(d -> "pothole".equals(d.label()) && d.confidence() >= minConfidence);
    }

    public double bestConfidence(List<YoloDetection> detections) {
        return detections.stream().mapToDouble(YoloDetection::confidence).max().orElse(0);
    }

    public String toJson(List<YoloDetection> detections) {
        try {
            return detections.isEmpty() ? null : objectMapper.writeValueAsString(detections);
        } catch (Exception e) {
            return null;
        }
    }
}
