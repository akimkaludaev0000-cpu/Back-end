package com.example.demo.config;

import com.example.demo.model.Incident;
import com.example.demo.model.IncidentStatus;
import com.example.demo.model.Report;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.ReportRepository;
import com.example.demo.service.StorageService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Демо-данные: при ПУСТОЙ базе создаёт ~18 заявок по районам Бишкека, чтобы карта и дашборд не были пустыми.
 * Отключается переменной SEED_ENABLED=false. Повторно не запускается: если в БД уже есть заявки, ничего не делает.
 *
 * ВАЖНО: координаты ПРИБЛИЗИТЕЛЬНЫЕ (в пределах города, по районам) — для демо карты этого достаточно.
 * Фото — настоящие снимки дефектов из resources/seed-photos (Wikimedia Commons, свободные лицензии, см. CREDITS.md),
 * но сделаны НЕ в Бишкеке. Проверку «до/после» на демо лучше показывать на заявке, созданной через POST /api/reports.
 */
@Slf4j
@Component
public class DataSeeder implements CommandLineRunner {

    private record Seed(String category, String department, IncidentStatus status, double lat, double lon,
                        int severity, int confirmations, int rejected, int daysAgo, String description) {}

    private static final List<Seed> SEEDS = List.of(
            // --- Центр
            new Seed("pothole", "Бишкекасфальтсервис", IncidentStatus.OPEN, 42.8768, 74.5990, 78, 6, 0, 2, "Глубокая яма на проезжей части в центре"),
            new Seed("open_manhole", "Бишкекводоканал", IncidentStatus.OPEN, 42.8731, 74.6052, 95, 4, 0, 1, "Открытый люк без крышки на проезжей части"),
            new Seed("broken_light", "Бишкексвет", IncidentStatus.IN_PROGRESS, 42.8795, 74.6118, 52, 2, 0, 5, "Не работает уличный фонарь на перекрёстке"),
            new Seed("trash", "Тазалык", IncidentStatus.RESOLVED, 42.8744, 74.6021, 40, 3, 0, 9, "Переполненные мусорные баки у остановки"),
            // --- Ленинский / Первомайский
            new Seed("pothole", "Бишкекасфальтсервис", IncidentStatus.OPEN, 42.8612, 74.5733, 66, 3, 0, 3, "Просадка асфальта на въезде во двор"),
            new Seed("damaged_stop", "Акимиат", IncidentStatus.OPEN, 42.8689, 74.6174, 58, 2, 0, 4, "Разбито остекление остановки"),
            new Seed("trash", "Тазалык", IncidentStatus.OPEN, 42.8821, 74.5898, 44, 5, 0, 6, "Стихийная свалка у жилого дома"),
            new Seed("pothole", "Бишкекасфальтсервис", IncidentStatus.RESOLVED, 42.8654, 74.5615, 60, 2, 1, 12, "Яма на дороге, заделана службой"),
            // --- Октябрьский / юг
            new Seed("open_manhole", "Бишкекводоканал", IncidentStatus.IN_PROGRESS, 42.8493, 74.6045, 90, 5, 0, 3, "Провалившийся люк на тротуаре"),
            new Seed("broken_light", "Бишкексвет", IncidentStatus.OPEN, 42.8522, 74.5821, 48, 1, 0, 1, "Фонарь мигает и гаснет"),
            new Seed("pothole", "Бишкекасфальтсервис", IncidentStatus.OPEN, 42.8576, 74.6290, 72, 4, 0, 2, "Серия ям на выезде из микрорайона"),
            new Seed("trash", "Тазалык", IncidentStatus.RESOLVED, 42.8438, 74.6122, 36, 2, 0, 10, "Вывезен мусор у контейнерной площадки"),
            // --- Свердловский / восток
            new Seed("damaged_stop", "Акимиат", IncidentStatus.IN_PROGRESS, 42.8884, 74.6321, 55, 3, 0, 7, "Сломана скамья и крыша остановки"),
            new Seed("pothole", "Бишкекасфальтсервис", IncidentStatus.OPEN, 42.8902, 74.6410, 81, 7, 0, 2, "Большая яма на оживлённой улице"),
            new Seed("broken_light", "Бишкексвет", IncidentStatus.RESOLVED, 42.8947, 74.6056, 42, 2, 2, 13, "Заменена лампа уличного фонаря"),
            new Seed("open_manhole", "Бишкекводоканал", IncidentStatus.OPEN, 42.9011, 74.5940, 88, 3, 0, 1, "Люк открыт рядом со школьным маршрутом"),
            // --- запад
            new Seed("trash", "Тазалык", IncidentStatus.OPEN, 42.8731, 74.5342, 38, 2, 0, 5, "Мусор вдоль дороги на окраине"),
            new Seed("other", "Акимиат", IncidentStatus.REJECTED, 42.8803, 74.5521, 30, 1, 0, 8, "Заявка отклонена: не городская проблема")
    );

    private final IncidentRepository incidents;
    private final ReportRepository reports;
    private final StorageService storage;
    private final boolean enabled;

    public DataSeeder(IncidentRepository incidents, ReportRepository reports,
                      StorageService storage,
                      @Value("${app.seed-enabled:true}") boolean enabled) {
        this.incidents = incidents;
        this.reports = reports;
        this.storage = storage;
        this.enabled = enabled;
    }

    @Override
    public void run(String... args) throws IOException {
        if (!enabled) {
            log.info("DataSeeder выключен (app.seed-enabled=false)");
            return;
        }
        upgradeSeedPhotos();
        if (incidents.count() > 0) {
            log.info("В БД уже есть заявки ({}), демо-данные не добавляю", incidents.count());
            return;
        }
        for (Seed s : SEEDS) {
            String before = ensurePlaceholder(s.category(), false);
            Incident i = new Incident();
            i.setCategory(s.category());
            i.setDepartment(s.department());
            i.setStatus(s.status());
            i.setLatitude(s.lat());
            i.setLongitude(s.lon());
            i.setSeverityScore(s.severity());
            i.setConfirmationsCount(s.confirmations());
            i.setRejectedAttempts(s.rejected());
            i.setBeforePhotoUrl(before);
            if (s.status() == IncidentStatus.RESOLVED) {
                i.setAfterPhotoUrl(ensurePlaceholder(s.category(), true));
            }
            i.setDescription(s.description());
            i.setCreatedAt(LocalDateTime.now().minusDays(s.daysAgo()).minusHours(s.severity() % 7));
            applySeedTimeline(i);
            i = incidents.save(i);

            // по одному Report на каждое подтверждение жителя
            List<Report> rs = new ArrayList<>();
            for (int n = 0; n < s.confirmations(); n++) {
                Report r = new Report();
                r.setIncident(i);
                r.setPhotoUrl(before);
                r.setComment(n == 0 ? s.description() : null);
                r.setCreatedAt(i.getCreatedAt().plusHours(n * 3L));
                rs.add(r);
            }
            reports.saveAll(rs);
        }
        log.info("DataSeeder: создано {} демо-заявок. Для проверки дедупликации отправьте POST /api/reports "
                        + "с lat=42.8768, lon=74.5990 и фото ямы — должен прийти isDuplicate=true",
                SEEDS.size());
    }

    // ---------------------------------------------------------------- фото демо-заявок

    /**
     * Настоящие фото из resources/seed-photos (Wikimedia Commons, авторы — в CREDITS.md).
     * У уже созданных демо-заявок (например, в Neon) ссылки на старые картинки-заглушки заменяются на настоящие фото.
     * Заявки жителей не трогаем: у них имена файлов — UUID, а не seed-*.
     */
    private void upgradeSeedPhotos() throws IOException {
        Map<String, String> oldToNew = new HashMap<>();
        for (String category : CATEGORIES) {
            for (boolean after : new boolean[]{false, true}) {
                String real = realPhotoUrl(category, after);
                if (real != null) {
                    oldToNew.put(placeholderUrl(category, after), real);
                }
            }
        }
        int changed = 0;
        for (Incident i : incidents.findAll()) {
            String b = oldToNew.get(i.getBeforePhotoUrl());
            String a = oldToNew.get(i.getAfterPhotoUrl());
            // демо-заявкам, созданным до появления дат «в работе / исправлено», проставляем их
            boolean timeline = isSeed(i) && applySeedTimeline(i);
            if (b != null || a != null || timeline) {
                if (b != null) i.setBeforePhotoUrl(b);
                if (a != null) i.setAfterPhotoUrl(a);
                incidents.save(i);
                changed++;
            }
        }
        for (Report r : reports.findAll()) {
            String p = oldToNew.get(r.getPhotoUrl());
            if (p != null) {
                r.setPhotoUrl(p);
                reports.save(r);
            }
        }
        if (changed > 0) {
            log.info("DataSeeder: обновлено {} демо-заявок (настоящие фото, даты «в работе / исправлено»)", changed);
        }
    }

    private static boolean isSeed(Incident i) {
        return i.getBeforePhotoUrl() != null && i.getBeforePhotoUrl().startsWith("/uploads/seed-");
    }

    /**
     * Демо-хронология: «в работе» — через сутки после создания, «исправлено» — за пару дней до сегодня.
     * Возвращает true, если что-то проставили. Даты в будущем не ставим.
     */
    private static boolean applySeedTimeline(Incident i) {
        LocalDateTime now = LocalDateTime.now();
        boolean changed = false;
        boolean worked = i.getStatus() == IncidentStatus.IN_PROGRESS || i.getStatus() == IncidentStatus.RESOLVED;
        if (worked && i.getStartedAt() == null) {
            LocalDateTime started = i.getCreatedAt().plusDays(1);
            i.setStartedAt(started.isAfter(now) ? now : started);
            changed = true;
        }
        if (i.getStatus() == IncidentStatus.RESOLVED && i.getResolvedAt() == null) {
            LocalDateTime resolved = i.getStartedAt().plusDays(2);
            i.setResolvedAt(resolved.isAfter(now) ? now : resolved);
            changed = true;
        }
        return changed;
    }

    private static final List<String> CATEGORIES =
            List.of("pothole", "trash", "open_manhole", "broken_light", "damaged_stop", "other");

    /** Настоящее фото, если оно есть в resources/seed-photos, иначе — сгенерированная заглушка. */
    private String ensurePlaceholder(String category, boolean after) throws IOException {
        String real = realPhotoUrl(category, after);
        return real != null ? real : generatedPlaceholder(category, after);
    }

    /** Кладёт фото из resources в БД под новым именем (seed-photo-...). null, если такого фото нет. */
    private String realPhotoUrl(String category, boolean after) throws IOException {
        String base = category + (after ? "-after" : "-before");
        ClassPathResource res = new ClassPathResource("seed-photos/" + base + ".jpg");
        if (!res.exists()) {
            return null;
        }
        byte[] bytes;
        try (var in = res.getInputStream()) {
            bytes = in.readAllBytes();
        }
        boolean png = bytes.length > 3 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N';
        // новое имя (не seed-*.png): старые заглушки браузеры могли закэшировать на 30 дней
        return storage.storeNamed("seed-photo-" + base + (png ? ".png" : ".jpg"), bytes, png ? "image/png" : "image/jpeg");
    }

    private static String placeholderUrl(String category, boolean after) {
        return "/uploads/seed-" + category + (after ? "-after" : "-before") + ".png";
    }

    /** Старая картинка-заглушка (на случай, если для категории нет настоящего фото). */
    private String generatedPlaceholder(String category, boolean after) throws IOException {
        String name = "seed-" + category + (after ? "-after" : "-before") + ".png";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(draw(category, after), "png", out);
        return storage.storeNamed(name, out.toByteArray(), "image/png");
    }

    /** Простая картинка без текста (шрифты в Docker-образе alpine могут отсутствовать): цвет категории + пятно «дефекта». */
    private static BufferedImage draw(String category, boolean after) {
        int w = 640, h = 400;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x4b5563));              // асфальт
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(0x6b7280));
        g.fillRect(0, h - 90, w, 90);                 // «тротуар»
        Color accent = switch (category) {
            case "pothole" -> new Color(0x111827);
            case "trash" -> new Color(0x92400e);
            case "open_manhole" -> new Color(0x000000);
            case "broken_light" -> new Color(0xfacc15);
            case "damaged_stop" -> new Color(0x2563eb);
            default -> new Color(0x9333ea);
        };
        if (after) {
            g.setColor(new Color(0x16a34a));          // зелёная «заплатка»: проблема устранена
            g.fill(new Ellipse2D.Double(w / 2.0 - 110, h / 2.0 - 60, 220, 120));
        } else {
            g.setColor(accent);
            g.fill(new Ellipse2D.Double(w / 2.0 - 110, h / 2.0 - 60, 220, 120));
            g.setColor(new Color(0xef4444));
            g.setStroke(new BasicStroke(6f));
            g.draw(new Ellipse2D.Double(w / 2.0 - 130, h / 2.0 - 80, 260, 160));
        }
        g.dispose();
        return img;
    }
}
