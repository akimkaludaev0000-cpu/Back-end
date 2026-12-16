package com.example.demo.dto;

import java.util.List;

/** Одна рамка от YOLO. Координаты нормированы 0..1 (доля ширины/высоты фото). */
public record YoloDetection(String label, double confidence, Box box) {

    public record Box(double x1, double y1, double x2, double y2) {}

    /** Ответ YOLO-сервиса (Hugging Face Space) целиком. */
    public record Response(List<YoloDetection> detections, int width, int height) {}
}
