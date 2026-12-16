package com.example.demo.exception;

/** Gemini решил, что на фото нет городской проблемы (селфи, кот, пустой стол). */
public class InvalidIssueException extends RuntimeException {
    public InvalidIssueException(String message) {
        super(message);
    }
}
