"""
Build the matcher's ingredient list.

    python tools/build_vocabulary.py

Writes ``MRS/database/ingredients.txt`` from two public medicine tables,
downloaded to ``dataset/sources/`` on the first run:

* Indian-Medicine-Dataset, MIT
* Assorted Medicine Dataset of Bangladesh, CC0

These print the names as English-language packets outside the US do. Missing ingredients go in
``MRS/database/ingredients_extra.txt`` and brands in ``brands_nepal.csv``; both
are kept by hand and never overwritten.

Their 150,000 brands are left out on purpose. A brand can hold different
medicines in different countries: see docs/matching-v2.md.
"""

from __future__ import annotations

import csv
import io
import re
import sys
import urllib.request
import zipfile
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from src.label_words import is_filler, normalised  # noqa: E402

SOURCES = ROOT / "dataset" / "sources"
DATABASE = ROOT / "MRS" / "database"
INDIA = (
    "india.csv",
    "https://raw.githubusercontent.com/junioralive/Indian-Medicine-Dataset/main/DATA/"
    "updated_indian_medicine_data.csv",
)
BANGLADESH = (
    "bangladesh.zip",
    "https://www.kaggle.com/api/v1/datasets/download/"
    "ahmedshahriarsakib/assorted-medicine-dataset-of-bangladesh",
)

# On a label as an excipient, the packaging, a salt, a warning or a description.
NOT_A_MEDICINE = set("""
water sugar sucrose lactose starch alcohol ethanol glucose honey talc vaccine saline
charcoal nicotine flavour flavor vitamin vitamins vitamine minerals mineral oil
antioxidants multivitamin extract protein milk soap base lanolin paraffin
dates coral grape basil dinar mudir ejaz sana
aluminium ammonium barium boron chromium copper silver magnesium ferrous dibasic
monobasic diabasic caprylic liposome cytochrome antacid irrigating espand
electrolytes eloctrolytes tetanus pertussis diphtheria methanol
acacia almond aspartame beeswax coconut cranberry fennel fructose ginger lavendar
peppermint pumpkin rhubarb saccharin saffron sesame sorbitol sucralose
""".split())


def download(source: tuple[str, str]) -> Path:
    name, url = source
    target = SOURCES / name
    if not target.exists():
        SOURCES.mkdir(parents=True, exist_ok=True)
        print(f"Downloading {name}")
        partial = target.with_suffix(".part")
        request = urllib.request.Request(url, headers={"User-Agent": "vocabulary-builder"})
        with urllib.request.urlopen(request, timeout=120) as response:
            partial.write_bytes(response.read())
        partial.replace(target)
    return target


def ingredients_in(composition: str) -> list[str]:
    """ "Amoxycillin (500mg) + Clavulanic Acid (125mg)" as its two names. """
    names = []
    for part in composition.split("+"):
        name = normalised(re.sub(r"\(.*?\)|\[.*?\]", " ", part)).split("/")[0]
        # A salt is dropped where a name is left without it: "cetirizine
        # hydrochloride" is cetirizine, but "sodium chloride" stays.
        words = name.split()
        while len(words) > 1 and is_filler(words[-1]) and not all(map(is_filler, words[:-1])):
            words.pop()
        name = " ".join(words)
        if re.fullmatch(r"[a-z][a-z0-9 \-]{3,40}", name) and name not in NOT_A_MEDICINE:
            names.append(name)
    return names


def main() -> int:
    counts: Counter[str] = Counter()

    with open(download(INDIA), encoding="utf-8", newline="") as file:
        for row in csv.DictReader(file):
            names = ingredients_in(row["short_composition1"] + "+" + row["short_composition2"])
            counts.update(set(names))

    with zipfile.ZipFile(download(BANGLADESH)) as archive:
        with archive.open("generic.csv") as raw:
            for row in csv.DictReader(io.TextIOWrapper(raw, "utf-8")):
                counts.update({name: 3 for name in ingredients_in(row["generic name"])})

    # A name in one or two of 250,000 rows is more often a typing error.
    ingredients = sorted(name for name, count in counts.items() if count >= 3)
    DATABASE.mkdir(parents=True, exist_ok=True)
    (DATABASE / "ingredients.txt").write_text(
        "\n".join(ingredients) + "\n", encoding="utf-8", newline="\n"
    )
    print(f"{len(ingredients)} ingredients")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
