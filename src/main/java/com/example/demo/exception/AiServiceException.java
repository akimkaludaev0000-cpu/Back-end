package com.example.demo.exception;

/** Gemini недоступен, вернул ошибку (лимиты, 5xx) или ответ, который не удалось разобрать. */
public class AiServiceException extends RuntimeException {
    public AiServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
