package com.example.demo.service;

import com.example.demo.dto.CvAnalysisResult;
import com.example.demo.dto.ReportResult;
import com.example.demo.dto.VerificationOutcome;
import com.example.demo.dto.VerifyResult;
import com.example.demo.dto.YoloDetection;
import com.example.demo.exception.AiServiceException;
import com.example.demo.exception.ConflictException;
import com.example.demo.exception.IncidentNotFoundException;
import com.example.demo.exception.InvalidIssueException;
import com.example.demo.model.Incident;
import com.example.demo.model.IncidentStatus;
import com.example.demo.model.Report;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.ReportRepository;
import com.example.demo.util.GeoUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Основная бизнес-логика SmartBishkek:
 *  1) приём обращения (ИИ-анализ -> дедупликация -> приоритет),
 *  2) верификация фото «до/после».
 *
 * Долгие вызовы Gemini (до 60 с) делаются ВНЕ транзакции, чтобы не держать соединение с БД.
 * Запись в БД выполняется короткой транзакцией через TransactionTemplate.
 */
@Slf4j
@Service
public class IncidentService {

    /** Дубликатом считаем только среди незакрытых заявок. */
    private static final List<IncidentStatus> ACTIVE_STATUSES =
            List.of(IncidentStatus.OPEN, IncidentStatus.IN_PROGRESS);

    private static final Set<String> CATEGORIES =
            Set.of("pothole", "trash", "open_manhole", "broken_light", "damaged_stop", "other");

    /** Запасной базовый вес, если Gemini вернул мусор в severityBase. Люк опаснее мусора. */
    private static final Map<String, Integer> DEFAULT_SEVERITY = Map.of(
            "open_manhole", 85,
            "pothole", 60,
            "damaged_stop", 45,
            "broken_light", 40,
            "trash", 35,
            "other", 30
    );

    /** Запасная служба, если Gemini не указал department. */
    private static final Map<String, String> DEFAULT_DEPARTMENT = Map.of(
            "pothole", "Бишкекасфальтсервис",
            "trash", "Тазалык",
            "open_manhole", "Бишкекводоканал",
            "broken_light", "Бишкексвет",
            "damaged_stop", "Акимиат",
            "other", "Акимиат"
    );

    private final GeminiVisionService vision;
    private final YoloService yolo;
    private final StorageService storage;
    private final IncidentRepository incidents;
    private final ReportRepository reports;
    private final TransactionTemplate tx;
    private final double dedupRadiusMeters;
    private final int duplicateBonus;

    public IncidentService(
            GeminiVisionService vision,
            YoloService yolo,
            StorageService storage,
            IncidentRepository incidents,
            ReportRepository reports,
            TransactionTemplate tx,
            @Value("${app.dedup-radius-meters:30}") double dedupRadiusMeters,
            @Value("${app.duplicate-bonus:5}") int duplicateBonus
    ) {
        this.vision = vision;
        this.yolo = yolo;
        this.storage = storage;
        this.incidents = incidents;
        this.reports = reports;
        this.tx = tx;
        this.dedupRadiusMeters = dedupRadiusMeters;
        this.duplicateBonus = duplicateBonus;
    }

    // =====================================================================
    //  1. ПРИЁМ ОБРАЩЕНИЯ
    // =====================================================================

    public ReportResult submitReport(MultipartFile file, double lat, double lon,
                                     String comment, Long reporterTelegramId) {
        validateCoordinates(lat, lon);

        // Шаг 1. Сохраняем фото на диск (заодно проверяем, что это JPEG/PNG/WebP)
        StorageService.StoredImage photo = storage.store(file);

        try {
            // Шаг 2. ИИ-анализ: Gemini и своя модель YOLO работают параллельно.
            CompletableFuture<List<YoloDetection>> yoloFuture = yolo.detectAsync(photo.bytes(), photo.mimeType());
            CvAnalysisResult cv = null;
            AiServiceException geminiError = null;
            try {
                cv = vision.analyzeIssue(photo.bytes(), photo.mimeType());
            } catch (AiServiceException e) {
                geminiError = e;
            }
            List<YoloDetection> detections = yoloFuture.join();
            boolean yoloPothole = yolo.hasConfidentPothole(detections);

            String aiSource = "gemini";
            if (cv == null || !cv.isValidIssue()) {
                if (yoloPothole) {
                    // Gemini недоступен или не увидел проблему, а YOLO уверенно нашёл яму
                    cv = yoloOnlyResult(detections);
                    aiSource = "yolo";
                } else if (geminiError != null) {
                    throw geminiError;
                }
            } else if (yoloPothole) {
                aiSource = "gemini+yolo";
            }

            // Если это не городская проблема — отклоняем с понятным текстом
            if (!cv.isValidIssue()) {
                throw new InvalidIssueException(
                        "На фото не обнаружена городская проблема. Сфотографируйте яму, мусор, "
                                + "открытый люк, сломанный фонарь или остановку крупным планом.");
            }

            String category = normalizeCategory(cv.category());
            final CvAnalysisResult analysis = cv;
            final String source = aiSource;
            final String detectionsJson = yolo.toJson(detections);

            // Шаги 3–5 (дедупликация, приоритет, сохранение) — одной короткой транзакцией
            return Objects.requireNonNull(tx.execute(status ->
                    persistReport(analysis, category, photo.url(), lat, lon, comment, reporterTelegramId,
                            source, detectionsJson)));

        } catch (RuntimeException e) {
            // Заявка не создана -> фото на диске больше никому не нужно
            storage.delete(photo.url());
            throw e;
        }
    }

    private ReportResult persistReport(CvAnalysisResult cv, String category, String photoUrl,
                                       double lat, double lon, String comment, Long telegramId,
                                       String aiSource, String detectionsJson) {
        // Шаг 3. Гео-дедупликация: ближайшая открытая заявка той же категории в радиусе ≤ 30 м
        Optional<Incident> nearest = findNearestActive(category, lat, lon);
        boolean duplicate = nearest.isPresent();
        Incident incident;

        if (duplicate) {
            incident = nearest.get();
            incident.setConfirmationsCount(incident.getConfirmationsCount() + 1);
            // Шаг 4a. Каждое подтверждение от жителей поднимает приоритет, максимум 100
            incident.setSeverityScore(clamp(incident.getSeverityScore() + duplicateBonus));
            log.info("Дубль: заявка #{} теперь имеет {} подтверждений, severity={}",
                    incident.getId(), incident.getConfirmationsCount(), incident.getSeverityScore());
        } else {
            incident = new Incident();
            incident.setCategory(category);
            incident.setDepartment(resolveDepartment(cv.department(), category));
            incident.setStatus(IncidentStatus.OPEN);
            incident.setLatitude(lat);
            incident.setLongitude(lon);
            incident.setBeforePhotoUrl(photoUrl);
            incident.setDescription(cv.shortDescription());
            incident.setAiSource(aiSource);
            incident.setYoloDetections(detectionsJson);
            incident.setConfirmationsCount(1);
            // Шаг 4b. Базовый вес: оценка Gemini или запасной вес категории
            incident.setSeverityScore(clamp(resolveBaseSeverity(cv.severityBase(), category)));
        }
        incident = incidents.save(incident);

        // Шаг 5. Каждое обращение жителя сохраняем как Report (и первое, и дубли)
        Report report = new Report();
        report.setIncident(incident);
        report.setReporterTelegramId(telegramId);
        report.setPhotoUrl(photoUrl);
        report.setComment(comment);
        reports.save(report);

        return new ReportResult(incident, duplicate);
    }

    private Optional<Incident> findNearestActive(String category, double lat, double lon) {
        return incidents.findByStatusInAndCategory(ACTIVE_STATUSES, category).stream()
                .filter(i -> GeoUtils.distanceMeters(lat, lon, i.getLatitude(), i.getLongitude())
                        <= dedupRadiusMeters)
                // если в радиус попали несколько — выбираем самую близкую
                .min(Comparator.comparingDouble(i ->
                        GeoUtils.distanceMeters(lat, lon, i.getLatitude(), i.getLongitude())));
    }

    // =====================================================================
    //  2. ВЕРИФИКАЦИЯ «ДО / ПОСЛЕ»
    // =====================================================================

    public VerificationOutcome verifyResolution(Long incidentId, MultipartFile afterFile) {
        Incident incident = incidents.findById(incidentId)
                .orElseThrow(() -> new IncidentNotFoundException(incidentId));

        if (incident.getStatus() == IncidentStatus.RESOLVED) {
            throw new ConflictException("Заявка #" + incidentId + " уже закрыта");
        }
        if (incident.getBeforePhotoUrl() == null) {
            throw new ConflictException("У заявки #" + incidentId + " нет фото «до» для сравнения");
        }

        StorageService.StoredImage after = storage.store(afterFile);
        try {
            // Фото «до» читаем с диска — оно сохранено при создании заявки
            byte[] beforeBytes = storage.readBytes(incident.getBeforePhotoUrl());
            String beforeMime = storage.mimeTypeOf(incident.getBeforePhotoUrl());

            VerifyResult vr = vision.verifyResolution(beforeBytes, beforeMime, after.bytes(), after.mimeType());
            boolean verified = vr.sameLocation() && vr.issueResolved();

            Incident saved = Objects.requireNonNull(tx.execute(status -> {
                // перечитываем внутри транзакции: пока ждали Gemini, заявку могли изменить
                Incident fresh = incidents.findById(incidentId)
                        .orElseThrow(() -> new IncidentNotFoundException(incidentId));
                if (verified) {
                    fresh.setStatus(IncidentStatus.RESOLVED);
                    fresh.setAfterPhotoUrl(after.url());
                    fresh.setResolvedAt(LocalDateTime.now());
                    if (fresh.getStartedAt() == null) {
                        fresh.setStartedAt(fresh.getResolvedAt());
                    }
                } else {
                    // фейковая отписка: заявка остаётся открытой, счётчик отказов растёт
                    fresh.setRejectedAttempts(fresh.getRejectedAttempts() + 1);
                }
                return incidents.save(fresh);
            }));

            if (!verified) {
                storage.delete(after.url()); // отклонённое фото на диске не нужно
            }
            log.info("Верификация заявки #{}: verified={}, sameLocation={}, причина: {}",
                    incidentId, verified, vr.sameLocation(), vr.reason());

            return new VerificationOutcome(verified, vr.sameLocation(), reasonOrDefault(vr, verified), saved);

        } catch (RuntimeException e) {
            storage.delete(after.url());
            throw e;
        }
    }

    // =====================================================================
    //  3. СЛУЖБА БЕРЁТ ЗАЯВКУ В РАБОТУ
    // =====================================================================

    /** OPEN -> IN_PROGRESS с отметкой времени. Повторный вызов для IN_PROGRESS ничего не меняет. */
    public Incident startWork(Long incidentId) {
        return Objects.requireNonNull(tx.execute(status -> {
            Incident incident = incidents.findById(incidentId)
                    .orElseThrow(() -> new IncidentNotFoundException(incidentId));
            switch (incident.getStatus()) {
                case IN_PROGRESS -> { return incident; }
                case RESOLVED -> throw new ConflictException("Заявка #" + incidentId + " уже исправлена");
                case REJECTED -> throw new ConflictException("Заявка #" + incidentId + " отклонена");
                default -> { }
            }
            incident.setStatus(IncidentStatus.IN_PROGRESS);
            incident.setStartedAt(LocalDateTime.now());
            return incidents.save(incident);
        }));
    }

    // =====================================================================
    //  Вспомогательные методы
    // =====================================================================

    /** Результат «как от Gemini», собранный только по YOLO (умеет находить лишь ямы). */
    private CvAnalysisResult yoloOnlyResult(List<YoloDetection> detections) {
        double conf = yolo.bestConfidence(detections);
        // базовый вес ямы (60) +5 за каждую дополнительную яму на фото, но не больше +20
        int severity = clamp(DEFAULT_SEVERITY.get("pothole") + 5 * (int) Math.min(4, detections.size() - 1));
        return new CvAnalysisResult(true, "pothole", conf, severity, null,
                "Яма на дороге (найдено моделью YOLO)");
    }

    private static void validateCoordinates(double lat, double lon) {
        if (Double.isNaN(lat) || Double.isNaN(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
            throw new IllegalArgumentException("Некорректные координаты: lat=" + lat + ", lon=" + lon);
        }
    }

    /** Gemini может вернуть "Pothole", "open manhole" или вообще что-то своё — приводим к известным категориям. */
    private static String normalizeCategory(String raw) {
        if (raw == null) {
            return "other";
        }
        String c = raw.trim().toLowerCase().replace(' ', '_').replace('-', '_');
        return CATEGORIES.contains(c) ? c : "other";
    }

    private static String resolveDepartment(String fromGemini, String category) {
        return (fromGemini == null || fromGemini.isBlank())
                ? DEFAULT_DEPARTMENT.getOrDefault(category, "Акимиат")
                : fromGemini.trim();
    }

    private static int resolveBaseSeverity(int fromGemini, String category) {
        // 1..100 — доверяем Gemini, иначе берём вес категории
        return (fromGemini >= 1 && fromGemini <= 100)
                ? fromGemini
                : DEFAULT_SEVERITY.getOrDefault(category, 30);
    }

    private static int clamp(int score) {
        return Math.max(0, Math.min(100, score));
    }

    private static String reasonOrDefault(VerifyResult vr, boolean verified) {
        if (vr.reason() != null && !vr.reason().isBlank()   ) {
            return vr.reason();
        }
        return verified ? "Проблема устранена" : "Проблема не устранена или фото снято в другом месте";
    }
}
