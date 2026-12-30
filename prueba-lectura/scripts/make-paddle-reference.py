"""Crea imágenes de texto inventado y la salida de referencia para PaddleReaderTest.

Usa los pasos oficiales de PaddleX 3.8.0 (los de PaddleOCR 3.8.0) entre los dos modelos y ejecuta los modelos con OpenCV,
igual que la app. No usa ninguna foto ni etiqueta real.
Uso: python scripts/make-paddle-reference.py
Necesita: paddleocr 3.8.0, opencv-contrib-python 5.1.0 y Pillow.
"""
from pathlib import Path

import cv2
import numpy as np
import yaml
from paddlex.inference.models.text_detection.processors import DBPostProcess, DetResizeForTest, NormalizeImage
from paddlex.inference.models.text_recognition.processors import CTCLabelDecode, OCRReisizeNormImg
from paddlex.inference.pipelines.components import CropByPolys, SortQuadBoxes
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[1] / "app/src"
MODELS = ROOT / "main/assets/models/paddle"
OUT = ROOT / "androidTest/assets/paddle"
FONT = "C:/Windows/Fonts/arial.ttf"

LINES = [
    "Ingredientes: harina de maíz 6,4%, azúcar, piñón (1,5%),",
    "jarabe de pingüino [agua, sal], corrector de acidez:",
    "ácido cítrico; limón en polvo y té verde.",
    "Puede contener trazas de cacahuete.",
]


def page(width, height, size, step, ink, paper, columns=1):
    image = Image.new("RGB", (width, height), paper)
    draw = ImageDraw.Draw(image)
    font = ImageFont.truetype(FONT, size)
    for column in range(columns):
        for index, line in enumerate(LINES):
            draw.text((40 + column * (width // columns), 40 + index * step), line, font=font, fill=ink)
    return image


IMAGES = {
    "plana": page(1100, 340, 34, 70, (30, 30, 30), (250, 245, 235)),
    "pequena": page(700, 190, 17, 30, (40, 40, 40), (255, 255, 255)),
    "inclinada": page(1200, 480, 34, 70, (30, 30, 30), (250, 245, 235)).rotate(
        4, resample=Image.BICUBIC, fillcolor=(250, 245, 235)
    ),
    "oscura": page(1100, 340, 34, 70, (255, 240, 200), (90, 20, 30)),
    "columnas": page(1500, 260, 24, 48, (30, 30, 30), (235, 235, 225), columns=2),
    # Se lee con errores: la app debe cometer los mismos que la versión oficial.
    "borrosa": page(520, 130, 12, 21, (110, 110, 110), (215, 210, 200)).filter(ImageFilter.GaussianBlur(1.1)),
}


def run(net, tensor):
    net.setInput(np.ascontiguousarray(tensor[None], dtype=np.float32))
    return net.forward()


def main():
    characters = yaml.safe_load((MODELS / "rec.yml").read_text(encoding="utf-8"))["PostProcess"]["character_dict"]
    det = cv2.dnn.readNetFromONNX(str(MODELS / "det.onnx"))
    rec = cv2.dnn.readNetFromONNX(str(MODELS / "rec.onnx"))
    # Ajustes de serie de PaddleOCR 3.8.0 para fotos (configs/pipelines/OCR.yaml).
    resize = DetResizeForTest(limit_side_len=64, limit_type="min", max_side_limit=4000)
    normalize = NormalizeImage(order="hwc")
    boxes_from = DBPostProcess(thresh=0.3, box_thresh=0.6, unclip_ratio=1.5)
    crop, sort, prepare = CropByPolys(), SortQuadBoxes(), OCRReisizeNormImg()
    decode = CTCLabelDecode(characters)
    OUT.mkdir(parents=True, exist_ok=True)
    for name, image in IMAGES.items():
        image.save(OUT / f"{name}.png")
        rgb = np.array(image)
        resized, shapes = resize([rgb])
        heat = run(det, normalize(resized)[0].transpose(2, 0, 1))
        boxes = sort(boxes_from([heat], shapes)[0][0])
        rows = []
        for box, line in zip(boxes, crop(rgb, boxes)):
            tensor = prepare([line])[0]
            text = decode([run(rec, tensor)])[0][0]
            rows.append(",".join(str(int(v)) for v in np.array(box).ravel()) + "\t" + text)
        (OUT / f"{name}.tsv").write_text("\n".join(rows) + "\n", encoding="utf-8", newline="\n")
        print(name, *rows, sep="\n  ")


main()
