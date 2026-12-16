package com.example.demo.service;

import com.example.demo.exception.StorageException;
import com.example.demo.model.StoredFile;
import com.example.demo.repository.StoredFileRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Хранение фото в БД (таблица stored_files). Публичный API тот же, что был у файлового хранилища,
 * поэтому остальной код (IncidentService, фронтенд) не меняется: URL по-прежнему вида /uploads/uuid.jpg.
 * Фото «до» нужно хранить долго: через несколько дней служба пришлёт фото «после», и мы прочитаем «до» обратно.
 */
@Service
public class StorageService {

    /** Результат сохранения: и URL для БД/фронта, и байты для немедленной отправки в Gemini. */
    public record StoredImage(String url, byte[] bytes, String mimeType) {}

    private static final String URL_PREFIX = "/uploads/";
    /** Допустимое имя файла: защита от «../» и прочих сюрпризов в чужих URL. */
    private static final Pattern SAFE_NAME = Pattern.compile("[A-Za-z0-9._-]{1,100}");

    private final StoredFileRepository files;

    public StorageService(StoredFileRepository files) {
        this.files = files;
    }

    /**
     * Сохраняет загруженное фото под уникальным именем (UUID) и возвращает URL вида /uploads/uuid.jpg.
     * Расширение и MIME определяются по «магическим байтам» файла, а не по имени и Content-Type от клиента — им доверять нельзя.
     */
    public StoredImage store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new StorageException("Файл не передан или пуст");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new StorageException("Не удалось прочитать загруженный файл", e);
        }

        String ext = detectExtension(bytes);
        if (ext == null) {
            throw new StorageException("Поддерживаются только фото JPEG, PNG или WebP");
        }

        String name = UUID.randomUUID() + "." + ext;
        String mime = mimeForExtension(ext);
        files.save(new StoredFile(name, mime, bytes));
        return new StoredImage(URL_PREFIX + name, bytes, mime);
    }

    /** Сохраняет файл под заданным именем, если такого ещё нет (нужно для демо-картинок DataSeeder). Возвращает URL. */
    public String storeNamed(String name, byte[] bytes, String mimeType) {
        if (!SAFE_NAME.matcher(name).matches()) {
            throw new StorageException("Недопустимое имя файла: " + name);
        }
        if (!files.existsById(name)) {
            files.save(new StoredFile(name, mimeType, bytes));
        }
        return URL_PREFIX + name;
    }

    /** Читает байты по URL (/uploads/x.jpg), полному URL (https://host/uploads/x.jpg) или просто имени файла. */
    public byte[] readBytes(String urlOrName) {
        return find(urlOrName).getData();
    }

    /** MIME-тип сохранённого файла (нужен для Gemini при сравнении «до/после»). */
    public String mimeTypeOf(String urlOrName) {
        return find(urlOrName).getMimeType();
    }

    /** Удаляет файл (например, если Gemini признал фото не городской проблемой). Тихо, если файла нет. */
    public void delete(String urlOrName) {
        try {
            files.deleteById(nameOf(urlOrName));
        } catch (RuntimeException ignored) {
            // файл уже удалён или БД недоступна — для вызывающего кода это не критично
        }
    }

    // ---------------------------------------------------------------- helpers

    private StoredFile find(String urlOrName) {
        String name = nameOf(urlOrName);
        return files.findById(name).orElseThrow(() -> new StorageException("Файл не найден: " + name));
    }

    /** «.../uploads/abc.jpg» -> «abc.jpg», с проверкой допустимых символов. */
    private static String nameOf(String urlOrName) {
        if (urlOrName == null || urlOrName.isBlank()) {
            throw new StorageException("Не указан файл");
        }
        String name = urlOrName.substring(urlOrName.lastIndexOf('/') + 1);
        if (!SAFE_NAME.matcher(name).matches()) {
            throw new StorageException("Недопустимое имя файла");
        }
        return name;
    }

    private static String detectExtension(byte[] b) {
        // JPEG: FF D8 FF
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        // PNG: 89 50 4E 47
        if (b.length >= 4 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "png";
        }
        // WebP: "RIFF" .... "WEBP"
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "webp";
        }
        return null;
    }

    private static String mimeForExtension(String ext) {
        return switch (ext) {
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            default -> "image/jpeg";
        };
    }
}
