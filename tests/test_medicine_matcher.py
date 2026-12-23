"""
Tests for v2's matcher and the label-word rules under it, against the shipped
ingredient list. The first class holds the mistakes v1 made.
"""

import pytest

from src.label_words import strength_in, words_in
from utils.helper.medicine_matcher import MedicineMatcher


@pytest.fixture(scope="module")
def matcher():
    return MedicineMatcher()


def names(matcher, *lines):
    return [match.name for match in matcher.read(list(lines)).matches]


class TestWhatV1GotWrong:
    def test_the_strength_is_the_one_on_the_packet(self, matcher):
        """v1 answered "ibuprofen 200mg"."""
        [match] = matcher.read(["ibuprofen 400mg"]).matches
        assert (match.name, match.strength) == ("ibuprofen", "400 mg")

    @pytest.mark.parametrize(
        "line, expected",
        [
            ("Paracetamol Tablets", "paracetamol"),
            ("Azithromycin Tablets IP", "azithromycin"),
            ("levocetirizine", "levocetirizine"),
            ("aceclofenac", "aceclofenac"),
        ],
    )
    def test_names_v1_missed(self, matcher, line, expected):
        assert names(matcher, line) == [expected]


class TestLookAlikes:
    """Naming the wrong medicine is worse than naming none."""

    @pytest.mark.parametrize(
        "name",
        ["omeprazole", "esomeprazole", "prednisone", "prednisolone", "cetirizine",
         "levocetirizine", "hydroxyzine", "hydralazine", "chlorpromazine", "chlorpropamide",
         "ofloxacin", "levofloxacin", "clonidine", "clonazepam"],
    )
    def test_a_name_read_correctly_is_never_its_neighbour(self, matcher, name):
        assert names(matcher, name) == [name]

    def test_a_name_between_two_medicines_is_uncertain(self, tmp_path):
        path = tmp_path / "names.txt"
        path.write_text("cefoxatine\ncefuxatine\n", encoding="utf-8")
        reading = MedicineMatcher([path], brand_paths=[]).read(["cefaxatine"])

        assert reading.matches == []
        assert reading.uncertain[0].candidates == ("cefoxatine", "cefuxatine")

    def test_a_clear_line_settles_an_uncertain_one(self, tmp_path):
        path = tmp_path / "names.txt"
        path.write_text("cefoxatine\ncefuxatine\n", encoding="utf-8")
        reading = MedicineMatcher([path], brand_paths=[]).read(["cefaxatine", "cefoxatine"])

        assert [match.name for match in reading.matches] == ["cefoxatine"]
        assert reading.uncertain == []

    def test_a_glued_word_is_never_cut_down_to_another_medicine(self, matcher):
        assert names(matcher, "xyzcetirizine") == []


class TestReadingLines:
    def test_a_misread_letter_lowers_the_confidence(self, matcher):
        [match] = matcher.read(["paracetamo1 500 mg"]).matches
        assert match.name == "paracetamol"
        assert 85 <= match.confidence < 100

    def test_lost_spaces(self, matcher):
        [match] = matcher.read(["ParacetamolTabletsIP500mg"]).matches
        assert (match.name, match.strength) == ("paracetamol", "500 mg")

    def test_two_medicines_on_a_line_have_no_strength(self, matcher):
        reading = matcher.read(["Ibuprofen 400 mg and Paracetamol Tablets"])
        assert [m.name for m in reading.matches] == ["ibuprofen", "paracetamol"]
        assert [m.strength for m in reading.matches] == [None, None]

    def test_repeats_are_reported_once_and_keep_the_strength(self, matcher):
        [match] = matcher.read(["Paracetamol", "Paracetamol 500 mg", "paracetamol"]).matches
        assert match.strength == "500 mg"

    def test_spellings_of_one_medicine_agree(self, matcher):
        assert names(matcher, "Amoxycillin", "Amoxicillin") == ["amoxicillin"]

    def test_a_salt_alone_is_not_a_medicine(self, matcher):
        assert names(matcher, "Diclofenac Potassium") == ["diclofenac"]
        assert names(matcher, "sodium chloride") == ["sodium chloride"]

    @pytest.mark.parametrize(
        "line",
        ["Store below 25°C, protect from light", "Keep out of reach of children",
         "Manufactured in Nepal by", "Batch No. 1234 Exp. 05/2027", "Aluminium tube", "Tablets", "", "   "],
    )
    def test_ordinary_label_text_names_nothing(self, matcher, line):
        reading = matcher.read([line])
        assert reading.matches == [] and reading.uncertain == []


class TestInactiveIngredients:
    def test_tablet_colours_are_not_medicines(self, matcher):
        assert names(
            matcher, "Pantoprazole 40 mg", "Colours: Titanium Dioxde IP, Iron Oxide Yellow",
            "Ferric Oxide USP-NF",
        ) == ["pantoprazole"]

    def test_the_salt_of_another_medicine_is_not_one(self, matcher):
        assert names(matcher, "Atorvastatin Calcium Tablets") == ["atorvastatin"]
        assert names(matcher, "calcium carbonate") == ["calcium carbonate"]
        assert names(matcher, "Ferrous Sulphate") == ["ferrous sulfate"]

    def test_vitamins_need_their_letter(self, matcher):
        assert names(matcher, "Vitamins and minerals for you") != ["vitamine"]
        assert names(matcher, "Vitamin-E Capsules") == ["vitamin e"]


class TestBrands:
    def test_a_brand_gives_its_ingredients(self, matcher):
        reading = matcher.read(["Cetamol 500"])
        assert [(m.name, m.matched_by) for m in reading.matches] == [("paracetamol", "brand")]

    def test_a_printed_ingredient_wins_over_a_brand(self, matcher):
        reading = matcher.read(["Cetamol", "Ibuprofen Tablets"])
        assert [(m.name, m.matched_by) for m in reading.matches] == [("ibuprofen", "ingredient")]

    def test_a_brand_must_be_spelled_exactly_and_stand_alone(self, matcher):
        assert names(matcher, "Cetamoll") == []
        assert names(matcher, "ask for cetamol today please") == []


class TestLabelWords:
    @pytest.mark.parametrize(
        "text, expected",
        [("500mg", "500 mg"), ("0.5 mg", "0.5 mg"), ("12,5 mg", "12.5 mg"), ("1% w/w", "1%"),
         ("125 mg/5 ml", "125 mg/5 ml"), ("250 µg", "250 mcg"), ("60 ml", None),
         ("400 mg + 325 mg", None), ("10 tablets", None)],
    )
    def test_strength(self, text, expected):
        assert strength_in(text) == expected

    def test_accents_and_trademarks_go(self):
        assert words_in("Paracétamol® 500 mg") == ["paracetamol"]
