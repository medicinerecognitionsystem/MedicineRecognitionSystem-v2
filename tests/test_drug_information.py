"""
Tests for the descriptions that come with the program (DrugInformation), against
the real file.
"""

import sqlite3
import threading

import pytest

from utils.helper.drug_information import FOUND, NO_LABEL, DrugInformation


@pytest.fixture(scope="module")
def descriptions():
    return DrugInformation()


def test_describes_an_ingredient(descriptions):
    status, info = descriptions.lookup("Ibuprofen")
    assert status == FOUND
    assert "pain reliever" in info["purpose"]
    assert info["do_not_use"]


def test_says_when_there_is_none(descriptions):
    assert descriptions.lookup("ornidazole") == (NO_LABEL, None)
    assert descriptions.lookup("") == (NO_LABEL, None)


def test_a_wrong_label_was_left_out(descriptions):
    """Its only label is of a birth control pill."""
    assert descriptions.lookup("ferrous bisglycinate").status == NO_LABEL


def test_one_result_per_name_in_order(descriptions):
    results = descriptions.lookup_all(["ibuprofen", "ornidazole", "cetirizine"])
    assert [result.status for result in results] == [FOUND, NO_LABEL, FOUND]


def test_works_from_several_threads(descriptions):
    results = []
    threads = [
        threading.Thread(target=lambda: results.append(descriptions.lookup("cetirizine").status))
        for _ in range(8)
    ]
    for thread in threads:
        thread.start()
    for thread in threads:
        thread.join()
    assert results == [FOUND] * 8


def test_does_not_start_without_its_file(tmp_path):
    with pytest.raises(sqlite3.OperationalError):
        DrugInformation(tmp_path / "missing.db")


def test_does_not_start_with_another_format(tmp_path):
    path = tmp_path / "other.db"
    sqlite3.connect(path).close()
    with pytest.raises(RuntimeError):
        DrugInformation(path)


def test_one_point_per_line(descriptions):
    assert "\n" in descriptions.lookup("warfarin").info["do_not_use"]


def test_finds_the_name_on_the_packet(descriptions):
    info = descriptions.lookup("paracetamol").info
    assert "acetaminophen" not in info["purpose"] + info["do_not_use"].lower()
