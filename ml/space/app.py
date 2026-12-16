"""SmartBishkek YOLO API: находит ямы на фото.

POST /detect  (multipart, поле file) ->
  {"detections": [{"label": "pothole", "confidence": 0.87,
                   "box": {"x1": 0.12, "y1": 0.40, "x2": 0.55, "y2": 0.81}}],
   "width": 1280, "height": 960}
Координаты рамок нормированы 0..1 (доля ширины/высоты) — фронту удобно рисовать поверх фото любого размера.
"""
import io
import os

from fastapi import FastAPI, File, HTTPException, UploadFile
from PIL import Image, ImageOps
from ultralytics import YOLO

MODEL_PATH = os.getenv("MODEL_PATH", "best.pt")
CONF = float(os.getenv("CONF", "0.35"))

model = YOLO(MODEL_PATH)
app = FastAPI(title="SmartBishkek YOLO")


@app.get("/")
def health():
    return {"status": "ok", "model": MODEL_PATH, "classes": model.names}


@app.post("/detect")
async def detect(file: UploadFile = File(...)):
    data = await file.read()
    if len(data) > 12 * 1024 * 1024:
        raise HTTPException(413, "Фото больше 12 МБ")
    try:
        img = ImageOps.exif_transpose(Image.open(io.BytesIO(data))).convert("RGB")
    except Exception:
        raise HTTPException(400, "Не удалось прочитать изображение")

    r = model.predict(img, conf=CONF, imgsz=640, verbose=False)[0]
    detections = [
        {
            "label": r.names[int(b.cls)],
            "confidence": round(float(b.conf), 3),
            "box": dict(zip(("x1", "y1", "x2", "y2"), (round(float(v), 4) for v in b.xyxyn[0]))),
        }
        for b in r.boxes
    ]
    detections.sort(key=lambda d: d["confidence"], reverse=True)
    return {"detections": detections, "width": img.width, "height": img.height}
