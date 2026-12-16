# SmartBishkek — Back-end

Система приёма и контроля городских проблем Бишкека (ямы, мусор, открытые люки, сломанные фонари, остановки).
Житель шлёт фото + геолокацию → ИИ (Gemini Vision) определяет тип дефекта и службу, склеивает дубли в радиусе 30 м,
считает приоритет 0–100, а при закрытии заявки сравнивает фото «до/после» и отклоняет фейковые отписки.

**Стек:** Java 21, Spring Boot 4.2, Maven, Spring Data JPA, H2 (локально) → PostgreSQL (прод), Gemini Vision.

## Быстрый старт (для фронтендера)

Нужны: JDK 21 и Maven (или просто откройте проект в IntelliJ IDEA).

```bash
# Windows PowerShell
$env:GEMINI_API_KEY="ваш_ключ"
mvn spring-boot:run

# macOS / Linux
export GEMINI_API_KEY=ваш_ключ
mvn spring-boot:run
```

* API: `http://localhost:8080/api/...`
* Загруженные фото: `http://localhost:8080/uploads/<файл>` (хранятся в БД)
* Консоль БД: `http://localhost:8080/h2-console` (JDBC URL: `jdbc:h2:file:./data/smartbishkek`, user `sa`, пароль пустой)
* CORS для `/api/**` открыт для всех источников — можно запускать фронт на любом порту.
* Без `GEMINI_API_KEY` сервер запустится, но ИИ-анализ фото работать не будет.

## Модель данных (что придёт во фронт)

`Incident`:

| поле | тип | описание |
|---|---|---|
| id | number | |
| category | string | `pothole`, `trash`, `open_manhole`, `broken_light`, `damaged_stop`, `other` |
| department | string | ответственная служба |
| status | string | `OPEN`, `IN_PROGRESS`, `RESOLVED`, `REJECTED` |
| latitude / longitude | number | координаты |
| severityScore | number | приоритет 0–100 |
| confirmationsCount | number | сколько жителей сообщили |
| rejectedAttempts | number | сколько фейковых отписок отклонил ИИ |
| beforePhotoUrl / afterPhotoUrl | string | относительные URL, например `/uploads/abc.jpg` |
| description | string | краткое описание от ИИ |
| aiSource | string \| null | кто распознал: `gemini`, `yolo` или `gemini+yolo` |
| yoloDetections | array \| null | рамки ям от нашей модели YOLO (см. ниже) |
| createdAt | string (ISO) | |

**Рамки YOLO** — можно нарисовать поверх фото «до». Координаты нормированы 0..1 (доля ширины/высоты),
поэтому подходят к фото любого размера: `left = x1 * ширина_картинки`, `top = y1 * высота` и т.д.

```json
"yoloDetections": [
  {"label": "pothole", "confidence": 0.87, "box": {"x1": 0.12, "y1": 0.40, "x2": 0.55, "y2": 0.81}}
]
```

## API

Базовый URL на проде: `https://smartbishkek-backend.onrender.com` (первый запрос после простоя — до минуты).
Базовый URL локально: `http://localhost:8080`. Все ответы — JSON. Фото в ответах — относительные URL (`/uploads/abc.jpg`),
полный адрес: `http://localhost:8080/uploads/abc.jpg`.

### POST `/api/reports` — отправить обращение
`multipart/form-data`: `file` (фото JPEG/PNG/WebP до 10 МБ), `lat`, `lon`, `comment` (необяз.), `reporterTelegramId` (необяз.).
ИИ-анализ занимает несколько секунд — на кнопке нужен индикатор загрузки.

```json
{
  "incident": {
    "id": 7, "category": "pothole", "department": "Бишкекасфальтсервис", "status": "OPEN",
    "latitude": 42.8746, "longitude": 74.5698, "severityScore": 70,
    "confirmationsCount": 1, "rejectedAttempts": 0,
    "beforePhotoUrl": "/uploads/3f2a.jpg", "afterPhotoUrl": null,
    "description": "Глубокая яма на проезжей части", "createdAt": "2026-12-17T10:15:30"
  },
  "isDuplicate": false
}
```
`isDuplicate: true` — рядом (≤ 30 м) уже была такая заявка: новая не создана, к существующей добавлено подтверждение.

### GET `/api/incidents?status=&category=` — список для карты
Оба фильтра необязательны. `status`: `OPEN | IN_PROGRESS | RESOLVED | REJECTED`. `category`: `pothole | trash | open_manhole | broken_light | damaged_stop | other`.
Ответ — массив инцидентов (формат как выше), новые сверху.

### POST `/api/incidents/{id}/verify` — закрыть заявку (фото «после»)
`multipart/form-data`: `file`.
```json
{ "verified": false, "sameLocation": true, "reason": "Яма на фото всё ещё видна", "incident": { "...": "rejectedAttempts вырос на 1" } }
```
`verified: true` -> статус заявки станет `RESOLVED`.

### GET `/api/stats` — дашборд
```json
{
  "total": 18,
  "byStatus": { "OPEN": 10, "IN_PROGRESS": 3, "RESOLVED": 5, "REJECTED": 0 },
  "byCategory": { "pothole": 8, "trash": 5, "open_manhole": 2, "broken_light": 3 },
  "rejectedByAi": 4,
  "totalConfirmations": 31
}
```

### GET `/api/health` — `{"status":"ok"}` (проверка, что сервер проснулся)

### Формат ошибок
Любая ошибка — `{"error": "КОД", "message": "Текст, который можно показать пользователю"}`:

| HTTP | error | когда |
|---|---|---|
| 400 | `BAD_REQUEST` | не фото, пустой файл, плохие координаты, неизвестный статус |
| 404 | `NOT_FOUND` | заявки с таким id нет |
| 409 | `CONFLICT` | заявка уже закрыта |
| 413 | `FILE_TOO_LARGE` | фото больше 10 МБ |
| 422 | `INVALID_ISSUE` | на фото нет городской проблемы (показать `message`) |
| 503 | `AI_UNAVAILABLE` | Gemini недоступен — предложить повторить |

### Быстрая проверка из терминала
```bash
curl -F "file=@pothole.jpg" -F "lat=42.8746" -F "lon=74.5698" -F "comment=яма у школы" http://localhost:8080/api/reports
curl "http://localhost:8080/api/incidents?status=OPEN"
curl -F "file=@after.jpg" http://localhost:8080/api/incidents/1/verify
curl http://localhost:8080/api/stats
```
(в Windows PowerShell используйте `curl.exe`, а не `curl`)

## Своя модель YOLO11n (детектор ям)

Работает **вместе с Gemini**, а не вместо него. При приёме фото обе модели запускаются параллельно:
* Gemini определяет категорию, службу, приоритет и описание (как раньше);
* YOLO находит ямы и отдаёт рамки (`yoloDetections`) — их рисует фронт;
* если Gemini недоступен или «не увидел» проблему, а YOLO уверенно (≥ 0.5) нашёл яму — заявка всё равно создаётся (`aiSource: "yolo"`);
* проверку «до/после» по-прежнему делает Gemini.

Если `YOLO_URL` не задан или Space не отвечает — всё работает как раньше, только на Gemini.

* `ml/train_yolo_colab.ipynb` — обучение в Google Colab (GPU T4, ~40–60 мин), датасет
  [Potholes Detection](https://huggingface.co/datasets/Ryukijano/Pothole-detection-Yolov8) (Roboflow, CC BY 4.0).
* `ml/space/` — API для Hugging Face Space (Docker): `POST /detect` → рамки.
* Переменные бэкенда: `YOLO_URL=https://<ник>-smartbishkek-yolo.hf.space`, `YOLO_MIN_CONF=0.5`.

## Деплой (Neon + Render)

1. **База (Neon).** Создайте проект на neon.com. В Connection details возьмите хост, имя БД, пользователя и пароль и соберите
   `DB_URL=jdbc:postgresql://<ХОСТ>/<БД>?sslmode=require` (префикс `jdbc:`, без логина и пароля внутри; параметр `channel_binding` убрать).
   Логин и пароль идут отдельно: `DB_USER`, `DB_PASSWORD`. Таблицы создаются сами при первом запуске (`ddl-auto: update`).
2. **Код в GitHub** (без ключей, проверьте `git status`).
3. **Сервис (Render).** New + -> Blueprint -> ваш репозиторий (прочитает `render.yaml`) или New + -> Web Service -> Docker.
   Задайте `GEMINI_API_KEY`, `DB_URL`, `DB_USER`, `DB_PASSWORD`. Если бэкенд лежит в подпапке репозитория, укажите её как Root Directory.
4. **Проверка:** `https://<ваш-сервис>.onrender.com/api/health` -> `{"status":"ok"}`, затем `/api/incidents` (после первого старта там 18 демо-заявок).
5. **Фронтенду** нужен этот HTTPS-адрес как базовый URL API.

Нюансы бесплатного Render: сервис засыпает через 15 минут без запросов и просыпается около минуты (JVM стартует ещё ~20-30 секунд),
поэтому перед показом откройте `/api/health` за 2-3 минуты. Фото хранятся в БД, а не на диске, поэтому при перезапусках не пропадают.

Локальная проверка образа (нужен Docker):
```bash
docker build -t smartbishkek .
docker run -p 8080:8080 -e GEMINI_API_KEY=ваш_ключ smartbishkek
```

## Безопасность

Ключи **не коммитим**: только переменные окружения (`GEMINI_API_KEY`, `DB_URL`, `DB_USER`, `DB_PASSWORD`).
Шаблон — `.env.example`. Папка `data/` (локальная БД) в `.gitignore`.
