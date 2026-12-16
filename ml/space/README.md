---
title: SmartBishkek YOLO
emoji: 🕳️
colorFrom: yellow
colorTo: gray
sdk: docker
app_port: 7860
pinned: false
---

# SmartBishkek YOLO — детектор ям

YOLO11n, дообученная на датасете Potholes Detection (Roboflow, CC BY 4.0).

* `GET /` — проверка, что модель загружена
* `POST /detect` — multipart, поле `file` (фото). Ответ: список рамок с `label`, `confidence`, `box` (координаты 0..1).

Файлы: `app.py`, `requirements.txt`, `Dockerfile`, `best.pt` (модель из Colab).
