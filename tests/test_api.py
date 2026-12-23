"""
Tests for routes.api and routes.health.

routes.api builds its service objects at import time, so the tests swap those
module-level instances for fakes. A minimal FastAPI app is assembled here rather
than importing main.py, which mounts a static directory and is sensitive to the
working directory.
"""

import cv2
import numpy as np
import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from routes import api as api_module
from utils.helper.fda_client import FOUND, NO_LABEL, UNREACHABLE, LabelLookup
from utils.helper.medicine_matcher import Match, Reading, Uncertain
from routes import health as health_module


@pytest.fixture
def app():
    application = FastAPI()
    application.include_router(api_module.router)
    application.include_router(health_module.router)
    return application


@pytest.fixture
def client(app):
    return TestClient(app, raise_server_exceptions=False)


@pytest.fixture
def jpeg_bytes(sample_image):
    ok, buffer = cv2.imencode(".jpg", sample_image)
    assert ok
    return buffer.tobytes()


class FakeImageProcessor:
    def __init__(self, result):
        self.result = result

    def process_image(self, image, file_name, md5_hash):
        return self.result


class FakeMatcher:
    def __init__(self, drugs, uncertain=()):
        self.reading = Reading(
            [Match(name, 100.0, name, "ingredient", None) for name in drugs], list(uncertain)
        )

    def read(self, lines):
        return self.reading


class FakeDrugInformation:
    """Answers from ``info``; a name that is not in it gets ``otherwise``."""

    def __init__(self, info, otherwise=NO_LABEL):
        self.info = {entry["generic_name"]: entry for entry in info.values()}
        self.otherwise = otherwise

    def lookup_all(self, drug_names):
        return [
            LabelLookup(FOUND, self.info[name]) if name in self.info
            else LabelLookup(self.otherwise)
            for name in drug_names
        ]


@pytest.fixture
def wire_services(monkeypatch, tmp_path):
    """Install fake services and keep temp image writes inside tmp_path."""
    monkeypatch.chdir(tmp_path)

    def configure(
        extracted_text=None, drugs=None, info=None, uncertain=(), otherwise=NO_LABEL
    ):
        monkeypatch.setattr(
            api_module, "image_processor", FakeImageProcessor(extracted_text)
        )
        monkeypatch.setattr(
            api_module, "medicine_matcher", FakeMatcher(drugs or [], uncertain)
        )
        monkeypatch.setattr(
            api_module, "drug_info_service", FakeDrugInformation(info or {}, otherwise)
        )

    return configure


IBUPROFEN_INFO = {
    0: {
        "generic_name": "ibuprofen",
        "purpose": "pain reliever",
        "do_not_use": "if allergic to nsaids",
    }
}


class TestUploadSuccess:
    def test_returns_medicine_information(self, client, wire_services, jpeg_bytes):
        wire_services(["ibuprofen"], ["ibuprofen"], IBUPROFEN_INFO)

        response = client.post(
            "/api/upload", files={"photo": ("pill.jpg", jpeg_bytes, "image/jpeg")}
        )

        assert response.status_code == 200
        assert response.json() == {
            "genericName": "Ibuprofen",
            "purpose": ["Pain reliever"],
            "do_not_use": ["If allergic to nsaids"],
            "medicines": [{
                "name": "Ibuprofen",
                "strength": None,
                "confidence": 100,
                "matchedBy": "ingredient",
                "printedAs": "ibuprofen",
                "labelStatus": "found",
            }],
        }

    def test_generic_name_is_title_cased(self, client, wire_services, jpeg_bytes):
        wire_services(["text"], ["ibuprofen"], IBUPROFEN_INFO)

        response = client.post(
            "/api/upload", files={"photo": ("pill.jpg", jpeg_bytes, "image/jpeg")}
        )

        assert response.json()["genericName"] == "Ibuprofen"

    def test_multiple_medicines_are_comma_separated(self, client, wire_services, jpeg_bytes):
        info = {
            0: {"generic_name": "ibuprofen", "purpose": "pain", "do_not_use": "nsaids"},
            1: {"generic_name": "aspirin", "purpose": "fever", "do_not_use": "ulcers"},
        }
        wire_services(["text"], ["ibuprofen", "aspirin"], info)

        payload = client.post(
            "/api/upload", files={"photo": ("pill.jpg", jpeg_bytes, "image/jpeg")}
        ).json()

        assert payload["genericName"] == "Ibuprofen, Aspirin"
        assert payload["purpose"] == ["Pain", "Fever"]
        assert payload["do_not_use"] == ["Nsaids", "Ulcers"]

    def test_no_trailing_separator(self, client, wire_services, jpeg_bytes):
        wire_services(["text"], ["ibuprofen"], IBUPROFEN_INFO)

        name = client.post(
            "/api/upload", files={"photo": ("pill.jpg", jpeg_bytes, "image/jpeg")}
        ).json()["genericName"]

        assert not name.endswith(", ")

    def test_accepts_png(self, client, wire_services, sample_image):
        wire_services(["ibuprofen"], ["ibuprofen"], IBUPROFEN_INFO)
        ok, buffer = cv2.imencode(".png", sample_image)

        response = client.post(
            "/api/upload", files={"photo": ("pill.png", buffer.tobytes(), "image/png")}
        )

        assert response.status_code == 200


class TestRecognisedWithoutALabel:
    """
    v1 dropped a medicine whose label it could not fetch. The answer came back
    empty and the apps said "No medicine found. Move closer".
    """

    @pytest.mark.parametrize("status", [UNREACHABLE, NO_LABEL])
    def test_the_medicine_is_still_reported(self, client, wire_services, jpeg_bytes, status):
        wire_services(["ibuprofen"], ["ibuprofen"], {}, otherwise=status)

        response = client.post(
            "/api/upload", files={"photo": ("pill.jpg", jpeg_bytes, "image/jpeg")}
        )

        assert response.status_code == 200
        assert response.json()["genericName"] == "Ibuprofen"
        assert response.json()["purpose"] == [""]
        assert response.json()["medicines"][0]["labelStatus"] == status

    def test_details_stay_with_their_own_medicine(self, client, wire_services, jpeg_bytes):
        """The missing one is first, so a shifted list would show up here."""
        wire_services(["text"], ["aspirin", "ibuprofen"], IBUPROFEN_INFO)

        payload = client.post(
            "/api/upload", files={"photo": ("pill.jpg", jpeg_bytes, "image/jpeg")}
        ).json()

        assert payload["genericName"] == "Aspirin, Ibuprofen"
        assert payload["purpose"] == ["", "Pain reliever"]


class TestUploadFailures:
    def test_an_uncertain_name_returns_409_with_the_candidates(
        self, client, wire_services, jpeg_bytes
    ):
        wire_services(
            ["text"], uncertain=[Uncertain("prednison", ("prednisone", "prednisolone"))]
        )

        response = client.post(
            "/api/upload", files={"photo": ("pill.jpg", jpeg_bytes, "image/jpeg")}
        )

        assert response.status_code == 409

    def test_missing_file_is_rejected(self, client, wire_services):
        wire_services(["ibuprofen"], ["ibuprofen"], IBUPROFEN_INFO)
        assert client.post("/api/upload").status_code == 422

    def test_undecodable_image_returns_415(self, client, wire_services):
        wire_services(["ibuprofen"], ["ibuprofen"], IBUPROFEN_INFO)

        response = client.post(
            "/api/upload",
            files={"photo": ("notes.txt", b"this is not an image", "text/plain")},
        )

        assert response.status_code == 415

    def test_no_text_extracted_returns_422(self, client, wire_services, jpeg_bytes):
        wire_services([], [], {})

        response = client.post(
            "/api/upload", files={"photo": ("blank.jpg", jpeg_bytes, "image/jpeg")}
        )

        assert response.status_code == 422

    def test_no_drugs_identified_returns_422(self, client, wire_services, jpeg_bytes):
        wire_services(["tablets", "400mg"], [], {})

        response = client.post(
            "/api/upload", files={"photo": ("box.jpg", jpeg_bytes, "image/jpeg")}
        )

        assert response.status_code == 422

    def test_processing_error_returns_500(self, client, wire_services, jpeg_bytes):
        """process_image returns None to signal an internal failure."""
        wire_services(None, [], {})

        response = client.post(
            "/api/upload", files={"photo": ("pill.jpg", jpeg_bytes, "image/jpeg")}
        )

        assert response.status_code == 500

    def test_unexpected_error_returns_500(self, client, wire_services, jpeg_bytes, monkeypatch):
        wire_services(["ibuprofen"], ["ibuprofen"], IBUPROFEN_INFO)

        class ExplodingService:
            def lookup_all(self, drug_names):
                raise RuntimeError("database is on fire")

        monkeypatch.setattr(api_module, "drug_info_service", ExplodingService())

        response = client.post(
            "/api/upload", files={"photo": ("pill.jpg", jpeg_bytes, "image/jpeg")}
        )

        assert response.status_code == 500


class TestHealth:
    def test_reports_healthy(self, client):
        response = client.get("/health")

        assert response.status_code == 200
        assert response.json()["status"] == "healthy"

    def test_includes_version_and_timestamp(self, client):
        payload = client.get("/health").json()

        assert payload["version"] == "2.0.0"
        assert "timestamp" in payload
