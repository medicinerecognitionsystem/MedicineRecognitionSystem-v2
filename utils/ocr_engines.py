"""
The OCR engines, behind one method.

Every engine has ``readtext(image)``, which takes an OpenCV image (BGR) and
returns ``(box, text, confidence)`` tuples: EasyOCR's shape, which the cache and
the tests already use. ``MRS_OCR_ENGINE`` picks the engine; RapidOCR is the
default. Packages are imported when an engine is built, so only the one in use
has to be installed.

========================  ===================================================
``rapidocr``              RapidOCR with the models it ships (PP-OCRv6 small)
``rapidocr-v5``           RapidOCR with PP-OCRv5 mobile
``easyocr``               What v1 used
``easyocr-rotated``       The same, also trying each line turned by 90 degrees
``paddleocr-vl``          PaddleOCR-VL 0.9B, served by llama.cpp's server
========================  ===================================================
"""

from __future__ import annotations

import base64
import json
import os
import threading
import urllib.request
from typing import Any, Callable, Dict, List, Tuple

Detection = Tuple[Any, str, float]

DEFAULT_ENGINE = "rapidocr"


class RapidOcrEngine:
    def __init__(self, version: str = ""):
        from rapidocr import RapidOCR

        params: Dict[str, Any] = {"Global.log_level": "error"}
        if version == "v5":
            from rapidocr import LangRec, ModelType, OCRVersion

            params.update({
                "Det.ocr_version": OCRVersion.PPOCRV5,
                "Det.model_type": ModelType.MOBILE,
                "Rec.ocr_version": OCRVersion.PPOCRV5,
                "Rec.model_type": ModelType.MOBILE,
                "Rec.lang_type": LangRec.EN,
            })
        self._engine = RapidOCR(params=params)

    def readtext(self, image) -> List[Detection]:
        output = self._engine(image)
        if output.txts is None:
            return []
        return [
            (box, text, float(score))
            for box, text, score in zip(output.boxes, output.txts, output.scores)
        ]


class EasyOcrEngine:
    """v1's engine, with v1's settings and its bundled models."""

    def __init__(self, angles=None):
        import PIL.Image

        # EasyOCR still uses the name Pillow 10 removed.
        if not hasattr(PIL.Image, "ANTIALIAS"):
            PIL.Image.ANTIALIAS = PIL.Image.LANCZOS
        import easyocr

        self._angles = angles
        self._reader = easyocr.Reader(
            ["en"], gpu=False, model_storage_directory="MRS/model/", download_enabled=False
        )

    def readtext(self, image) -> List[Detection]:
        return self._reader.readtext(image, rotation_info=self._angles)


class PaddleOcrVlEngine:
    """
    PaddleOCR-VL through a running ``llama-server`` (see docs/ocr-engines.md).

    It is a language model that writes out the text it sees. It reports neither
    boxes nor a confidence, so boxes are empty and the confidence is 1.0, which
    means "not reported" rather than "certain".
    """

    def __init__(self, url: str = ""):
        self.url = (url or os.environ.get("MRS_VL_URL", "http://127.0.0.1:8111")).rstrip("/")

    def readtext(self, image) -> List[Detection]:
        import cv2

        ok, encoded = cv2.imencode(".jpg", image)
        if not ok:
            raise ValueError("could not encode the image")
        picture = base64.b64encode(encoded.tobytes()).decode()
        body = json.dumps({
            "temperature": 0,
            "max_tokens": 1024,
            "messages": [{
                "role": "user",
                "content": [
                    {"type": "image_url",
                     "image_url": {"url": f"data:image/jpeg;base64,{picture}"}},
                    {"type": "text", "text": "OCR:"},
                ],
            }],
        }).encode()
        request = urllib.request.Request(
            f"{self.url}/v1/chat/completions", body, {"Content-Type": "application/json"}
        )
        with urllib.request.urlopen(request, timeout=300) as response:
            answer = json.load(response)
        text = answer["choices"][0]["message"]["content"] or ""
        return [([], line.strip(), 1.0) for line in text.splitlines() if line.strip()]


ENGINES: Dict[str, Callable[[], Any]] = {
    "rapidocr": RapidOcrEngine,
    "rapidocr-v5": lambda: RapidOcrEngine("v5"),
    "easyocr": EasyOcrEngine,
    "easyocr-rotated": lambda: EasyOcrEngine([90, 180, 270]),
    "paddleocr-vl": PaddleOcrVlEngine,
}


class _OneAtATime:
    """Requests run in threads, and the engines do not promise to be thread-safe."""

    def __init__(self, engine):
        self._engine = engine
        self._lock = threading.Lock()

    def readtext(self, image) -> List[Detection]:
        with self._lock:
            return self._engine.readtext(image)


def engine_name() -> str:
    """The engine to use, from ``MRS_OCR_ENGINE``."""
    name = os.environ.get("MRS_OCR_ENGINE", "").strip().lower() or DEFAULT_ENGINE
    if name not in ENGINES:
        raise ValueError(f"MRS_OCR_ENGINE is '{name}'; choose one of {', '.join(ENGINES)}")
    return name


def create_engine(name: str):
    return _OneAtATime(ENGINES[name]())
