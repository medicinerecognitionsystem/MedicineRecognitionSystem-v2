"""
Read every labelled photo with one OCR engine and save what it saw.

    python benchmark/run_ocr.py rapidocr
    python benchmark/run_ocr.py easyocr --groups test foil

Results go to ``benchmark/ocr/<engine>.json``, one entry per photo with the text,
its confidence and the seconds taken. Matching is scored separately, by
``score.py``, so the matcher can change without reading the photos again. Photos
already in the file are skipped; delete it to start over.
"""

import argparse
import csv
import json
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

import cv2  # noqa: E402

from utils.ocr_engines import ENGINES, create_engine  # noqa: E402

GROUPS = ["english", "test", "foil", "pack", "foreign", "blank"]


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("engine", choices=ENGINES)
    parser.add_argument("--groups", nargs="+", default=GROUPS, choices=GROUPS)
    arguments = parser.parse_args()

    target = ROOT / "benchmark" / "ocr" / f"{arguments.engine}.json"
    results = json.loads(target.read_text("utf-8")) if target.exists() else {}
    with open(ROOT / "dataset" / "labels.csv", encoding="utf-8", newline="") as file:
        rows = [row for row in csv.DictReader(file) if row["group"] in arguments.groups]
    rows.sort(key=lambda row: arguments.groups.index(row["group"]))

    engine = create_engine(arguments.engine)
    warmed_up = False
    for number, row in enumerate(rows, 1):
        if row["photo"] in results:
            continue
        image = cv2.imread(str(ROOT / "dataset" / "photos" / row["photo"]))
        if image is None:
            print(f"missing: {row['photo']} (run tools/fetch_dataset.py)", file=sys.stderr)
            continue
        if not warmed_up:  # the first call also loads and compiles things
            engine.readtext(cv2.resize(image, (320, 320)))
            warmed_up = True
        started = time.perf_counter()
        detections = engine.readtext(image)
        seconds = time.perf_counter() - started
        results[row["photo"]] = {
            "seconds": round(seconds, 3),
            "lines": [[text, round(float(score), 3)] for _, text, score in detections],
        }
        target.write_text(json.dumps(results, ensure_ascii=False, indent=0), "utf-8")
        print(f"{number}/{len(rows)} {row['photo']} {seconds:.1f}s", flush=True)


if __name__ == "__main__":
    main()
