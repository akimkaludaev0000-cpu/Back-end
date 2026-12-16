package com.example.demo.exception;

/**
 * Ошибка работы с файлами (пустой файл, не фото, файл не найден, сбой диска).
 * На Этапе 3 её перехватит @RestControllerAdvice и превратит в понятный JSON-ответ.
 */
public class StorageException extends RuntimeException {

    public StorageException(String message) {
        super(message);
    }

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
