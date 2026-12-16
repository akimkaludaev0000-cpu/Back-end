package com.example.demo.exception;

import com.example.demo.dto.ApiError;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/**
 * Превращает исключения в понятный JSON {error, message} с правильным HTTP-статусом.
 * Фронтенд и Telegram-бот смотрят на поле "error" (машинный код) и показывают "message" человеку.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(InvalidIssueException.class)
    public ResponseEntity<ApiError> invalidIssue(InvalidIssueException e) {
        return build(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_ISSUE", e.getMessage());
    }

    @ExceptionHandler(IncidentNotFoundException.class)
    public ResponseEntity<ApiError> notFound(IncidentNotFoundException e) {
        return build(HttpStatus.NOT_FOUND, "NOT_FOUND", e.getMessage());
    }

    @ExceptionHandler({StorageException.class, IllegalArgumentException.class, TypeMismatchException.class})
    public ResponseEntity<ApiError> badRequest(Exception e) {
        String msg = (e instanceof TypeMismatchException)
                ? "Неверный формат параметра запроса (проверьте lat, lon, id)"
                : e.getMessage();
        return build(HttpStatus.BAD_REQUEST, "BAD_REQUEST", msg);
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiError> conflict(ConflictException e) {
        return build(HttpStatus.CONFLICT, "CONFLICT", e.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> tooLarge(MaxUploadSizeExceededException e) {
        return build(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "Фото слишком большое (максимум 10 МБ)");
    }

    @ExceptionHandler(AiServiceException.class)
    public ResponseEntity<ApiError> aiDown(AiServiceException e) {
        log.error("Сбой ИИ-сервиса", e);
        return build(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE",
                "ИИ-анализ временно недоступен, попробуйте через минуту");
    }

    /**
     * Всё остальное. Стандартные ошибки Spring MVC (нет параметра file, слишком большой файл,
     * не тот Content-Type) реализуют ErrorResponse — отдаём их родной статус (400/413/415), а не 500.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> other(Exception e) {
        if (e instanceof ErrorResponse er) {
            String detail = er.getBody().getDetail();
            return ResponseEntity.status(er.getStatusCode())
                    .body(new ApiError("REQUEST_ERROR", detail != null ? detail : "Некорректный запрос"));
        }
        log.error("Необработанная ошибка", e);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Внутренняя ошибка сервера");
    }

    private static ResponseEntity<ApiError> build(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new ApiError(code, message));
    }
}
