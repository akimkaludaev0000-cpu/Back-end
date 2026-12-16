package com.example.demo.exception;

public class IncidentNotFoundException extends RuntimeException {
    public IncidentNotFoundException(Long id) {
        super("Заявка #" + id + " не найдена");
    }
}
