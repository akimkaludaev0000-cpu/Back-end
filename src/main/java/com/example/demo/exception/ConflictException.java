package com.example.demo.exception;

/** Действие невозможно в текущем состоянии заявки (например, она уже закрыта). */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
