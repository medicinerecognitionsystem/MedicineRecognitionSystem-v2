"""
Finds the medicines a label names.

Differs from v1's ``DrugMatcher`` (kept for the comparison in ``benchmark/``) in
what it compares and in what it does when unsure:

* It compares ingredient names only. Strengths, dosage forms and pharmacopoeia
  marks are set aside first (``src/label_words.py``).
* It searches ingredient names in the international spelling, not US
  product names.
* A misread name that is about as close to a second medicine is reported as
  uncertain, with both, instead of as the closer one.
* A brand is used only when no ingredient can be read, and only when it is
  spelled exactly.

Scores come from the project's own edit distance, ``src.Levenshtein``.
"""

from __future__ import annotations

import csv
import logging
from functools import lru_cache
from pathlib import Path
from typing import Dict, Iterable, List, NamedTuple, Optional, Tuple

from src.label_words import is_filler, normalised, strength_in, words_in
from src.Levenshtein import levenshtein_ratio

logger = logging.getLogger("medicine_matcher.py")

DATABASE = Path("MRS/database")

# Set from benchmark/results.md: see docs/matching-v2.md before changing them.
THRESHOLD = 85.0
MARGIN = 8.0
SHORTEST_FUZZY = 6
LONGEST_NAME_IN_WORDS = 4

# Spellings of one medicine. Without this, the two spellings would count as two
# close candidates and every such name would be "uncertain".
SAME_MEDICINE = {
    "amoxycillin": "amoxicillin",
    "acetaminophen": "paracetamol",
    "albuterol": "salbutamol",
    "lignocaine": "lidocaine",
    "frusemide": "furosemide",
    "cephalexin": "cefalexin",
    "beclomethasone": "beclometasone",
    "sulphadiazine": "sulfadiazine",
    "silver sulphadiazine": "silver sulfadiazine",
    "sulphamethoxazole": "sulfamethoxazole",
    "tazobactum": "tazobactam",
    "chlorphenamine": "chlorpheniramine",
    "acetylsalicylic acid": "aspirin",
    "tocoferol": "tocopherol",
    "mecobalamin": "methylcobalamin",
    "clavulanate": "clavulanic acid",
    "potassium clavulanate": "clavulanic acid",
    "dabigatran etexilate": "dabigatran",
    "candesartan cilexetil": "candesartan",
    "dapagliflozin propanediol": "dapagliflozin",
    "alendronate": "alendronic acid",
    "etophylline": "etofylline",
    "zinc sulphate": "zinc sulfate",
    "ferrous sulphate": "ferrous sulfate",
    "oral rehydration salt": "oral rehydration salts",
}

# Read as names so that they are not taken for something close to them, and then
# left out. Tablets are coloured with the first four, so a label that says
# "Colour: Titanium Dioxide" would otherwise be two medicines. The rest say
# nothing alone: "calcium" is usually the end of "atorvastatin calcium".
NOT_THE_MEDICINE = frozenset({
    "titanium dioxide", "ferric oxide", "iron oxide", "iron oxides", "ferric", "iron",
    "elemental iron", "elemental zinc", "elemental calcium", "calcium",
    "vitamin", "vitamins", "vitamine",
})


class Match(NamedTuple):
    name: str
    """The ingredient, in the spelling this project uses."""
    confidence: float
    """Similarity of the printed name to the ingredient's, 0 to 100."""
    printed_as: str
    matched_by: str
    """``ingredient`` or ``brand``."""
    strength: Optional[str]


class Uncertain(NamedTuple):
    """A name that could be more than one medicine."""

    printed_as: str
    candidates: Tuple[str, ...]


class Reading(NamedTuple):
    matches: List[Match]
    uncertain: List[Uncertain]


def canonical(name: str) -> str:
    return SAME_MEDICINE.get(name, name)


class MedicineMatcher:
    def __init__(
        self,
        ingredient_paths: Iterable[Path] = (
            DATABASE / "ingredients.txt", DATABASE / "ingredients_extra.txt",
        ),
        brand_paths: Iterable[Path] = (DATABASE / "brands_nepal.csv",),
        threshold: float = THRESHOLD,
        margin: float = MARGIN,
    ):
        self.threshold = threshold
        self.margin = margin
        self.ingredients = {
            line.strip()
            for path in ingredient_paths
            for line in Path(path).read_text(encoding="utf-8").splitlines()
            if line.strip()
        }
        self.ingredients |= set(SAME_MEDICINE) | set(SAME_MEDICINE.values()) | NOT_THE_MEDICINE
        self._by_length: Dict[int, List[str]] = {}
        for name in sorted(self.ingredients):
            self._by_length.setdefault(len(name), []).append(name)
        self.brands: Dict[str, Tuple[str, ...]] = {}
        for path in brand_paths:
            if Path(path).exists():
                with open(path, encoding="utf-8", newline="") as file:
                    for row in csv.DictReader(file):
                        self.brands[row["brand"]] = tuple(row["ingredients"].split("+"))
        self._closest = lru_cache(maxsize=4096)(self._scan)

    # -- public -------------------------------------------------------------

    def read(self, lines: List[str]) -> Reading:
        """The medicines named in the lines an OCR engine read."""
        matches: Dict[str, Match] = {}
        uncertain: Dict[str, Uncertain] = {}
        for line in lines:
            found, unsure = self._read_line(line)
            for match in found:
                known = matches.get(match.name)
                if known is None or match.confidence > known.confidence:
                    strength = match.strength or (known.strength if known else None)
                    matches[match.name] = match._replace(strength=strength)
                elif known.strength is None and match.strength:
                    matches[match.name] = known._replace(strength=match.strength)
            for item in unsure:
                uncertain.setdefault(item.printed_as, item)

        # Labels repeat the name, so another line often settles a doubtful one.
        open_questions = [
            item for item in uncertain.values()
            if not any(name in matches for name in item.candidates)
        ]
        if not matches and not open_questions:
            matches = {match.name: match for match in self._read_brands(lines)}
        reading = Reading(list(matches.values()), open_questions)
        logger.info(f"Read {reading}")
        return reading

    # -- ingredients --------------------------------------------------------

    def _read_line(self, line: str) -> Tuple[List[Match], List[Uncertain]]:
        words = [part for word in words_in(line) for part in self._unglued(word)]
        names: List[Tuple[str, float, str]] = []
        unsure: List[Uncertain] = []

        start = 0
        while start < len(words):
            step = 1
            # Longest first, so "folic acid" is not left as "folic".
            for size in range(min(LONGEST_NAME_IN_WORDS, len(words) - start), 0, -1):
                piece = words[start:start + size]
                if is_filler(piece[-1]) and " ".join(piece) not in self.ingredients:
                    continue
                if is_filler(piece[0]) and " ".join(piece) not in self.ingredients:
                    continue
                printed = " ".join(piece)
                candidates = self._closest(printed)
                if not candidates:
                    continue
                if len(candidates) == 1:
                    name, score = candidates[0]
                    if name not in NOT_THE_MEDICINE:
                        names.append((name, score, printed))
                else:
                    unsure.append(Uncertain(printed, tuple(n for n, _ in candidates)))
                step = size
                break
            start += step

        # A line with two medicines gives no way to tell whose strength it is.
        strength = strength_in(line) if len({name for name, _, _ in names}) == 1 else None
        return [Match(n, round(s, 1), p, "ingredient", strength) for n, s, p in names], unsure

    def _scan(self, printed: str) -> Tuple[Tuple[str, float], ...]:
        """
        The medicine a printed name is closest to; several if they are about as
        close; none if nothing is close enough.
        """
        if printed in self.ingredients:
            return ((canonical(printed), 100.0),)
        if len(printed) < SHORTEST_FUZZY or is_filler(printed):
            return ()

        floor = self.threshold - self.margin
        scores: Dict[str, float] = {}
        # A score cannot exceed shorter / longer, which bounds the lengths.
        shortest = int(len(printed) * floor / 100)
        longest = int(len(printed) * 100 / floor) + 1
        for length in range(max(SHORTEST_FUZZY, shortest), longest + 1):
            for name in self._by_length.get(length, ()):
                score = levenshtein_ratio(printed, name)
                if score >= floor:
                    medicine = canonical(name)
                    scores[medicine] = max(score, scores.get(medicine, 0.0))
        if not scores:
            return ()
        best = max(scores.values())
        if best < self.threshold:
            return ()
        close = [item for item in scores.items() if item[1] > best - self.margin]
        return tuple(sorted(close, key=lambda item: (-item[1], item[0])))

    @lru_cache(maxsize=4096)
    def _unglued(self, word: str) -> Tuple[str, ...]:
        """
        "paracetamoltablets" as its two words: OCR often drops the space.

        Split only when every piece is known, so "levocetirizine" can never lose
        its first letters and become cetirizine.
        """
        if word in self.ingredients or is_filler(word) or len(word) < SHORTEST_FUZZY:
            return (word,)
        if word.replace("-", " ") in self.ingredients:  # "vitamin-e"
            return tuple(word.split("-"))
        # best[i]: the split of word[:i] with the fewest pieces.
        best: List[Optional[Tuple[str, ...]]] = [()] + [None] * len(word)
        for end in range(1, len(word) + 1):
            for start in range(end):
                before, piece = best[start], word[start:end]
                if before is None:
                    continue
                known = piece in self.ingredients or (len(piece) > 1 and is_filler(piece))
                if known and (best[end] is None or len(before) + 1 < len(best[end])):
                    best[end] = before + (piece,)
        pieces = best[-1]
        if pieces and any(piece in self.ingredients for piece in pieces):
            return pieces
        return (word,)

    # -- brands -------------------------------------------------------------

    def _read_brands(self, lines: List[str]) -> List[Match]:
        """The first line that is a brand and nothing else but form and strength."""
        for line in lines:
            words = [word for word in words_in(line) if not is_filler(word)]
            brand = " ".join(words)
            if brand in self.brands:
                ingredients = self.brands[brand]
                strength = strength_in(line) if len(ingredients) == 1 else None
                return [
                    Match(canonical(name), 100.0, normalised(line).strip(), "brand", strength)
                    for name in ingredients
                ]
        return []
