"""The phone apps carry a copy of the name list, which must not fall behind."""

import pytest

from tools.export_quick_names import TARGETS, quick_names
from utils.helper.medicine_matcher import MedicineMatcher


@pytest.mark.parametrize("target", TARGETS, ids=["android", "ios"])
def test_the_apps_have_the_current_names(target):
    assert target.read_text(encoding="utf-8") == quick_names(MedicineMatcher())


def test_names_are_spelled_as_the_server_spells_them():
    lines = dict(line.split("\t") for line in quick_names(MedicineMatcher()).splitlines())
    assert lines["acetaminophen"] == "Paracetamol"
    assert lines["silver sulphadiazine"] == "Silver Sulfadiazine"
    assert lines["titanium dioxide"] == ""
