"""
Tests for utils.helper.label_text. The texts are what openFDA answered on
2026-12-23, shortened where marked, unless noted.
"""

import re

import pytest

from routes.api import capitalized
from utils.helper.label_text import mark_references, points


def lines(text, name="amlodipine"):
    return points(mark_references(text), name).split("\n")


def test_amlodipine_warning_is_said_once():
    full = (
        "Amlodipine besylate tablets are contraindicated in patients with known "
        "sensitivity to amlodipine."
    )
    assert lines(f"Known sensitivity to amlodipine ( 4 ) {full}") == [full]
    assert lines(f"{full} \u2022 Known sensitivity to amlodipine ()") == [full]


@pytest.mark.parametrize("bullet", ["\u2022", "\u25a0", "\u25cf", "\u043e", "\uf06e", "\u00b7", "o"])
def test_bullets_become_new_lines(bullet):
    text = f"for the treatment of: {bullet} Hypertension ( 1.1 ) {bullet} Angina"
    assert lines(text) == ["for the treatment of:", "Hypertension", "Angina"]


def test_letters_and_signs_that_are_not_bullets_stay():
    for text in ("beta 2 -adrenergic agonist", "vitamin o complex", "\u22652 mg/L * a note"):
        assert lines(text) == [text]


def test_over_the_counter_warnings_without_any_mark_are_separated():
    assert lines(
        "Do not use if you are allergic to acetaminophen or any of the inactive ingredients in "
        "this product with any other drug containing acetaminophen (prescription or "
        "nonprescription). If you are not sure whether a drug contains acetaminophen, ask a "
        "doctor or pharmacist."
    ) == [
        "Do not use if you are allergic to acetaminophen or any of the inactive ingredients in "
        "this product",
        "with any other drug containing acetaminophen (prescription or nonprescription). If you "
        "are not sure whether a drug contains acetaminophen, ask a doctor or pharmacist.",
    ]
    assert lines(
        "Do not use \u2022 if you have ever had an allergic reaction to ibuprofen or any other pain "
        "reliever/fever reducer \u2022 right before or after heart surgery"
    ) == [
        "Do not use if you have ever had an allergic reaction to ibuprofen or any other pain "
        "reliever/fever reducer",
        "right before or after heart surgery",
    ]


def test_an_unfinished_line_is_not_broken():
    for text in (
        "Do not use this product if you have ever had an allergic reaction to it",
        "Do not use together with any other drug containing aspirin",
        "Do not use in patients with ( 5.1 ) Addison's disease",
    ):
        assert len(lines(text)) == 1


def test_a_summary_after_the_full_list_is_left_out():
    assert lines(
        "Metformin hydrochloride tablets are contraindicated in patients with: Severe renal "
        "impairment [see Warnings and Precautions (5.1)]. Hypersensitivity to metformin. "
        "Severe renal impairment ( 4 , 5.1 ) Hypersensitivity to metformin ( 4 )",
        "metformin",
    ) == [
        "Metformin hydrochloride tablets are contraindicated in patients with:",
        "Severe renal impairment.",
        "Hypersensitivity to metformin.",
    ]


def test_what_only_looks_like_a_repeat_stays():
    # Made up: each would lose or change a warning.
    different = "Known sensitivity to amlodipine or eggs ( 4 ) Amlodipine tablets are " \
        "contraindicated in patients with known sensitivity to amlodipine."
    assert len(lines(different)) == 2
    children = "Asthma ( 4 ) In children, amlodipine is contraindicated in patients with asthma."
    assert len(lines(children)) == 2
    groups = "Contraindicated in adults with: \u2022 Asthma \u2022 Gout " \
        "Contraindicated in children with: \u2022 Gout \u2022 Asthma ( 4 )"
    assert sum("Asthma" in line for line in lines(groups)) == 2
    # From hydrocortisone: the advice belongs to each point.
    advice = "Do not use \u2022 in the genital area. Consult a doctor. " \
        "\u2022 for diaper rash. Consult a doctor."
    assert sum("Consult" in line for line in lines(advice, "hydrocortisone")) == 2


def test_no_word_is_lost_or_changed():
    text = (
        "Do not use if you have trouble or pain swallowing food, vomiting with blood, or bloody or "
        "black stools. These may be signs of a serious condition. See your doctor. with other acid "
        "reducers"
    )
    assert " ".join(lines(text, "famotidine")) == text
    assert re.findall(r"\w+", " ".join(lines(text))) == re.findall(r"\w+", text)


def test_the_answer_has_a_capital_on_each_line():
    assert capitalized("do not use if a\nright before b") == "Do not use if a\nRight before b"
    assert capitalized(None) == ""
