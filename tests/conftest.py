"""
Shared pytest fixtures and test bootstrapping.

The project root must be importable (``src``, ``utils``, ``routes``, ...), so it is
added to the path here. No OCR engine is needed: each is imported only when it is
built, and every test injects a fake reader.
"""

import sys
from pathlib import Path

import pytest

PROJECT_ROOT = Path(__file__).resolve().parent.parent
if str(PROJECT_ROOT) not in sys.path:
    sys.path.insert(0, str(PROJECT_ROOT))


# ---------------------------------------------------------------------------
# Fixtures
# ---------------------------------------------------------------------------

SAMPLE_DRUG_NAMES = [
    "ibuprofen",
    "acetaminophen",
    "paracetamol",
    "amoxicillin",
    "aspirin",
    "cetirizine",
    "omeprazole",
    "metformin",
    "azithromycin",
    "loratadine",
    "dextromethorphan hydrobromide",
]


@pytest.fixture
def ndc_file(tmp_path):
    """A small stand-in for the NDC generic-name list."""
    path = tmp_path / "ndc_generic-names.txt"
    path.write_text("\n".join(SAMPLE_DRUG_NAMES) + "\n", encoding="utf-8")
    return path


@pytest.fixture
def drug_matcher(ndc_file):
    """
    A DrugMatcher backed by the sample name list, using the shipped defaults:
    classic Levenshtein scoring at the calibrated threshold of 75.
    """
    from utils.helper.drug_matcher import DrugMatcher

    return DrugMatcher(str(ndc_file), similarity_threshold=75)


@pytest.fixture
def sample_image():
    """A small blank BGR image, valid input for OpenCV encoding."""
    import numpy as np

    return np.full((40, 60, 3), 255, dtype=np.uint8)


@pytest.fixture
def fda_payload():
    """A trimmed openFDA label response."""
    return {
        "results": [
            {
                "purpose": ["Pain reliever/fever reducer"],
                "do_not_use": ["Do not use with other drugs containing NSAIDs"],
            }
        ]
    }
