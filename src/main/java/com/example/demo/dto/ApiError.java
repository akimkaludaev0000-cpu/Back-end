package com.example.demo.dto;

/** Единый формат ошибок для фронта: {"error": "КОД", "message": "Текст для пользователя"}. */
public record ApiError(String error, String message) {}
