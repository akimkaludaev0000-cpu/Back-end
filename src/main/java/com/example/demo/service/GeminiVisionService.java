package com.example.demo.service;

import com.example.demo.dto.CvAnalysisResult;
import com.example.demo.dto.VerifyResult;
import com.example.demo.exception.AiServiceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class GeminiVisionService {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    /** Модели по порядку: если первая не ответила, пробуем следующую. */
    private final List<String> models;

    private static final String ANALYZE_PROMPT = """
            Ты — CV-диспетчер городских проблем Бишкека.
            Проанализируй фото и верни ТОЛЬКО валидный JSON без пояснений:
            {
              "isValidIssue": true,
              "category": "pothole | trash | open_manhole | broken_light | damaged_stop | other",
              "confidence": 0.95,
              "severityBase": 70,
              "department": "Бишкекасфальтсервис | Тазалык | Бишкексвет | Бишкекводоканал | Акимиат",
              "shortDescription": "до 10 слов на русском"
            }
            Если на фото нет городской проблемы (селфи, кот, пустой стол), верни isValidIssue: false.
            """;

    private static final String VERIFY_PROMPT = """
            Ты — инспектор контроля качества ремонта в Бишкеке.
            Тебе даны два фото: ПЕРВОЕ — проблема ДО ремонта, ВТОРОЕ — отчёт службы ПОСЛЕ ремонта.
            Сравни их и верни ТОЛЬКО валидный JSON без пояснений:
            {
              "sameLocation": true,
              "issueResolved": true,
              "reason": "краткое объяснение до 15 слов на русском"
            }
            Если второе фото снято в другом месте, ставь sameLocation: false и issueResolved: false.
            """;

    public GeminiVisionService(
            @Value("${gemini.api-key}") String apiKey,
            @Value("${gemini.base-url}") String baseUrl,
            @Value("${gemini.models}") String modelsCsv,
            ObjectMapper objectMapper
    ) {
        this.objectMapper = objectMapper;
        this.models = java.util.Arrays.stream(modelsCsv.split(",")).map(String::trim).filter(m -> !m.isEmpty()).toList();
        if (apiKey == null || apiKey.isBlank()) {
            log.warn("GEMINI_API_KEY не задан — вызовы Gemini будут падать с 401/403");
        }
        // Таймауты: без них зависший Gemini повесит запрос жителя навсегда
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(Duration.ofSeconds(60));
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .build();
    }

    public CvAnalysisResult analyzeIssue(byte[] imageBytes, String mimeType) {
        String dataUrl = toDataUrl(imageBytes, mimeType);
        List<Map<String, Object>> userContent = List.of(
                Map.of("type", "text", "text", "Определи городской дефект на фото."),
                Map.of("type", "image_url", "image_url", Map.of("url", dataUrl))
        );
        String json = callGeminiWithFallback(ANALYZE_PROMPT, userContent);
        return parseJson(json, CvAnalysisResult.class);
    }

    public VerifyResult verifyResolution(
            byte[] beforeBytes, String beforeMime,
            byte[] afterBytes, String afterMime
    ) {
        List<Map<String, Object>> userContent = List.of(
                Map.of("type", "text", "text", "Первое фото — ДО ремонта, второе — ПОСЛЕ. Проверь, устранена ли проблема."),
                Map.of("type", "image_url", "image_url", Map.of("url", toDataUrl(beforeBytes, beforeMime))),
                Map.of("type", "image_url", "image_url", Map.of("url", toDataUrl(afterBytes, afterMime)))
        );
        String json = callGeminiWithFallback(VERIFY_PROMPT, userContent);
        return parseJson(json, VerifyResult.class);
    }

    private String callGeminiWithFallback(String systemPrompt, List<Map<String, Object>> userContent) {
        Exception lastError = null;
        for (String model : models) {
            try {
                Map<String, Object> body = Map.of(
                        "model", model,
                        "temperature", 0,
                        "response_format", Map.of("type", "json_object"),
                        "messages", List.of(
                                Map.of("role", "system", "content", systemPrompt),
                                Map.of("role", "user", "content", userContent)
                        )
                );

                String rawResponse = restClient.post()
                        .uri("/chat/completions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(String.class);

                // path(0) вместо get(0): не бросает NPE, если choices пустой
                String content = objectMapper.readTree(rawResponse)
                        .path("choices").path(0).path("message").path("content").textValue();
                if (content == null || content.isBlank()) {
                    throw new IllegalStateException("Пустой ответ модели: " + rawResponse);
                }
                return content;
            } catch (Exception e) {
                lastError = e;
                log.warn("Модель {} не ответила ({}), пробую следующую", model, e.getMessage());
            }
        }
        throw new AiServiceException("Все модели Gemini недоступны: "
                + (lastError != null ? lastError.getMessage() : ""), lastError);
    }

    private <T> T parseJson(String raw, Class<T> targetClass) {
        try {
            // На случай, если модель обернула JSON в ```json ... ```
            String cleaned = raw.trim().replaceAll("^```(?:json)?\\s*|\\s*```$", "");
            return objectMapper.readValue(cleaned, targetClass);
        } catch (Exception e) {
            throw new AiServiceException("Не удалось разобрать ответ Gemini: " + raw, e);
        }
    }

    private String toDataUrl(byte[] bytes, String mimeType) {
        String safeMime = (mimeType == null || mimeType.isBlank()) ? "image/jpeg" : mimeType;
        return "data:" + safeMime + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }
}