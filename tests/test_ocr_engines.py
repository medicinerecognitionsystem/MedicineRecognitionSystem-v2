"""The engine choice. No engine is built here: that needs its package."""

import pytest

from utils import ocr_engines
from utils.image_processor import ImageProcessor


def test_rapidocr_is_the_default(monkeypatch):
    monkeypatch.delenv("MRS_OCR_ENGINE", raising=False)
    assert ocr_engines.engine_name() == "rapidocr"


def test_the_environment_chooses(monkeypatch):
    monkeypatch.setenv("MRS_OCR_ENGINE", " EasyOCR ")
    assert ocr_engines.engine_name() == "easyocr"


def test_an_unknown_engine_is_refused_by_name(monkeypatch):
    monkeypatch.setenv("MRS_OCR_ENGINE", "tesseract")
    with pytest.raises(ValueError, match="tesseract.*rapidocr"):
        ocr_engines.engine_name()


def test_engines_do_not_share_cached_text(monkeypatch, tmp_path):
    def cache_name(engine):
        monkeypatch.setenv("MRS_OCR_ENGINE", engine)
        return ImageProcessor(str(tmp_path / "m"), str(tmp_path / "c"))._cache_name("abc")

    assert cache_name("rapidocr") != cache_name("easyocr")
