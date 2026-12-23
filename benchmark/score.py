"""
Score the saved OCR text against ``dataset/labels.csv``.

    python benchmark/score.py                     # EasyOCR and RapidOCR
    python benchmark/score.py --thresholds        # v2's matcher, 70 to 95
    python benchmark/score.py --details rapidocr  # what went wrong, photo by photo

A photo counts as

* **right**: every ingredient on the label, and nothing else
* **partial**: some of them, and nothing else
* **wrong**: at least one medicine the label does not name; the dangerous one
* **unsure**: no medicine, but a "could be X or Y"
* **nothing**: no medicine found

Photos in the ``blank`` group show no readable name, so there "nothing" is right.
"""

from __future__ import annotations

import argparse
import csv
import json
import logging
import re
import statistics
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))
sys.stdout.reconfigure(encoding="utf-8")

from utils.helper.drug_matcher import DrugMatcher  # noqa: E402
from utils.helper.medicine_matcher import (  # noqa: E402
    SAME_MEDICINE, MedicineMatcher, canonical,
)

OUTCOMES = ["right", "partial", "wrong", "unsure", "nothing"]
DATABASE = ROOT / "MRS" / "database"


def load_labels() -> dict[str, dict]:
    with open(ROOT / "dataset" / "labels.csv", encoding="utf-8", newline="") as file:
        return {
            row["photo"]: {
                "group": row["group"],
                "ingredients": set(filter(None, row["ingredients"].split("+"))),
                "also": set(filter(None, row["also_printed"].split("+"))),
                "strength": row["strength"],
                "brand": row["brand"],
            }
            for row in csv.DictReader(file)
        }


def lines_of(result: dict) -> list[str]:
    """The filter ImageProcessor applies before matching."""
    return [t.lower() for t, score in result["lines"] if len(t) > 3 and score * 100 > 25]


class V1:
    """v1's matcher. Its names carry strengths and forms, so a name is judged by
    the ingredients in it, which is generous to v1: "ibuprofen 200mg" on a
    400 mg packet still counts as ibuprofen."""

    def __init__(self, reader: MedicineMatcher):
        self.matcher = DrugMatcher(str(DATABASE / "ndc_generic-names.txt"))
        self.reader = reader

    def names(self, lines):
        found = set()
        for name in self.matcher.identify_drugs(lines):
            inside = {match.name for match in self.reader.read([name]).matches}
            found |= inside or {name}
        return found, False, {}


class V2:
    def __init__(self, matcher: MedicineMatcher):
        self.matcher = matcher

    def names(self, lines):
        reading = self.matcher.read(lines)
        strengths = {match.name: match.strength for match in reading.matches}
        return set(strengths), bool(reading.uncertain), strengths


def was_read(name: str, lines: list[str]) -> bool:
    """Whether the name is in the text, letter for letter. No matcher involved."""
    def letters(text: str) -> str:
        return re.sub("[^a-z0-9]", "", text.lower())

    text = letters("".join(lines))
    spellings = {name} | {k for k, v in SAME_MEDICINE.items() if v == canonical(name)}
    return any(letters(spelling) in text for spelling in spellings | {canonical(name)})


def outcome(label: dict, found: set, unsure: bool) -> str:
    wanted = {canonical(name).replace("sulph", "sulf") for name in label["ingredients"]}
    found = {name.replace("sulph", "sulf") for name in found}  # two spellings
    # "fluticasone furoate" is fluticasone: naming its salt is not a mistake.
    found = {next((w for w in wanted if name.startswith(w + " ")), name) for name in found}
    allowed = wanted | {canonical(name) for name in label["also"]}
    if found - allowed:
        return "wrong"
    if not found:
        return "unsure" if unsure else "nothing"
    return "right" if wanted <= found else "partial"


def score(matcher, results: dict, labels: dict, photos) -> dict:
    groups: dict[str, Counter] = {}
    strengths = Counter()
    for photo in photos:
        label = labels[photo]
        found, unsure, read_strengths = matcher.names(lines_of(results[photo]))
        verdict = outcome(label, found, unsure)
        if label["group"] == "blank" and verdict == "nothing":
            verdict = "right"
        groups.setdefault(label["group"], Counter())[verdict] += 1
        if label["strength"] and verdict == "right":
            got = next((read_strengths[n] for n in read_strengths
                        if n in {canonical(i) for i in label["ingredients"]}), None)
            strengths["missing" if not got else
                      "right" if got == label["strength"] else "wrong"] += 1
    return {"groups": groups, "strengths": strengths}


def table(title: str, rows: list[tuple[str, Counter]]) -> None:
    print(f"\n### {title}\n\n| | photos | " + " | ".join(OUTCOMES) + " |")
    print("|---|" + "---:|" * (len(OUTCOMES) + 1))
    for name, counts in rows:
        total = sum(counts.values())
        cells = [f"{counts[o]} ({counts[o] / total:.0%})" if total else "0" for o in OUTCOMES]
        print(f"| {name} | {total} | " + " | ".join(cells) + " |")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--thresholds", action="store_true")
    parser.add_argument("--details", metavar="ENGINE")
    parser.add_argument("--engines", nargs="+", default=["easyocr", "easyocr-rotated", "rapidocr"])
    parser.add_argument("--groups", nargs="+", default=["english", "test", "foil", "pack", "foreign", "blank"])
    arguments = parser.parse_args()
    logging.disable(logging.CRITICAL)

    labels = load_labels()
    engines = {
        path.stem: json.loads(path.read_text("utf-8"))
        for path in sorted((ROOT / "benchmark" / "ocr").glob("*.json"))
        if path.stem in {*arguments.engines, arguments.details}
    }
    reader = MedicineMatcher()

    if arguments.details:
        for photo, result in engines[arguments.details].items():
            label = labels.get(photo)
            if label is None or label["group"] not in arguments.groups:
                continue
            reading = reader.read(lines_of(result))
            verdict = outcome(label, {m.name for m in reading.matches}, bool(reading.uncertain))
            strengths = {m.strength for m in reading.matches} - {None}
            bad_strength = label["strength"] and strengths - {label["strength"]}
            if (verdict != "right" and label["group"] != "blank") or bad_strength or (
                label["group"] == "blank" and verdict != "nothing"
            ):
                print(f"\n{photo} {verdict}: want {label['ingredients']} {label['strength']}")
                for match in reading.matches:
                    print("   got", tuple(match))
                for item in reading.uncertain:
                    print("   unsure", tuple(item))
                if verdict in ("nothing", "partial", "unsure"):
                    print("   text", [t for t, _ in result["lines"]][:60])
        return

    if arguments.thresholds:
        for engine, results in engines.items():
            rows = []
            for threshold in (70, 75, 80, 85, 90, 95):
                for margin in (0.001, 8):
                    matcher = V2(MedicineMatcher(threshold=threshold, margin=margin))
                    photos = [p for p in results if p in labels and labels[p]["group"] in arguments.groups]
                    total = sum(score(matcher, results, labels, photos)["groups"].values(), Counter())
                    rows.append((f"{threshold}%" + ("" if margin < 1 else ", unsure when close"), total))
            table(engine, rows)
        return

    matchers = {"v1 matcher": V1(reader), "v2 matcher": V2(reader)}
    for group in arguments.groups:
        shared = [
            p for p in labels
            if labels[p]["group"] == group and all(p in r for r in engines.values())
        ]
        rows = []
        for engine, results in engines.items():
            photos = [p for p in results if labels.get(p, {}).get("group") == group]
            if not photos:
                continue
            for name, matcher in matchers.items():
                counts = score(matcher, results, labels, photos)["groups"].get(group, Counter())
                rows.append((f"{engine}, {name}", counts))
        table(f"{group} ({len(shared)} photos read by every engine)", rows)

    print("\n### Names read letter for letter, without a matcher\n")
    print("| | ingredient names | brand names |\n|---|---:|---:|")
    for engine, results in engines.items():
        photos = [p for p in results if labels.get(p, {}).get("group") in arguments.groups]
        text = {p: [t for t, _ in results[p]["lines"]] for p in photos}
        generic = [was_read(n, text[p]) for p in photos for n in labels[p]["ingredients"]]
        brand = [was_read(labels[p]["brand"], text[p]) for p in photos if labels[p]["brand"]]
        cells = [f"{sum(x)} of {len(x)} ({sum(x) / len(x):.0%})" if x else "-" for x in (generic, brand)]
        print(f"| {engine} | " + " | ".join(cells) + " |")

    print("\n### Strength, where the medicine was right (v2 matcher)\n")
    print("| | right | wrong | not read |\n|---|---:|---:|---:|")
    for engine, results in engines.items():
        photos = [p for p in results if labels.get(p, {}).get("group") in arguments.groups]
        s = score(matchers["v2 matcher"], results, labels, photos)["strengths"]
        print(f"| {engine} | {s['right']} | {s['wrong']} | {s['missing']} |")

    print("\n### Seconds per photo\n\n| | photos | median | slowest |\n|---|---:|---:|---:|")
    for engine, results in engines.items():
        seconds = [r["seconds"] for p, r in results.items()
                   if labels.get(p, {}).get("group") in arguments.groups]
        if not seconds:
            continue
        print(f"| {engine} | {len(seconds)} | {statistics.median(seconds):.1f} | {max(seconds):.1f} |")


if __name__ == "__main__":
    main()
