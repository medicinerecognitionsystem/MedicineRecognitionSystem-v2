"""
Download the label photographs the benchmark runs on.

    python tools/fetch_dataset.py

Takes an evenly spaced sample from four public datasets, scales each photo to
at most 2000 pixels on its longer side, and stores it in ``dataset/photos/``.
The sample is the same on every run, and photos already present are skipped.

The photos are not in the repository: they belong to their authors. See
``dataset/README.md`` for the sources and licences. What each photo shows is in
``dataset/labels.csv``, which is in the repository.
"""

from __future__ import annotations

import io
import json
import sys
import urllib.parse
import urllib.request
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image, ImageOps

ROOT = Path(__file__).resolve().parent.parent
PHOTOS = ROOT / "dataset" / "photos"
LONGEST_SIDE = 2000

KAGGLE = "https://www.kaggle.com/api/v1/datasets"
NEPALI = "achbipin/7-type-of-nepali-medicine-strip-images"
STRIPS = "amirbr/medicine-strip-dataset"
FOIL = "gomathiprabu304/medicine-package-images"
TUNISIAN = "Malek-Messaoudi/Tunisian_Medicine_Boxes"
IMAGE_SUFFIXES = (".jpg", ".jpeg", ".png", ".webp")


def get(url: str) -> bytes:
    request = urllib.request.Request(url, headers={"User-Agent": "dataset-fetcher"})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(request, timeout=90) as response:
                return response.read()
        except OSError:
            if attempt == 2:
                raise
    raise AssertionError("unreachable")


def spread(items: list, count: int) -> list:
    """`count` items, evenly spaced, so neighbouring near-duplicates are rare."""
    if len(items) <= count:
        return list(items)
    return [items[int((i + 0.5) * len(items) / count)] for i in range(count)]


def save(data: bytes, target: Path) -> None:
    if data[:2] == b"PK":  # Kaggle zips some single files
        with zipfile.ZipFile(io.BytesIO(data)) as archive:
            data = archive.read(archive.namelist()[0])
    image = ImageOps.exif_transpose(Image.open(io.BytesIO(data))).convert("RGB")
    image.thumbnail((LONGEST_SIDE, LONGEST_SIDE))
    target.parent.mkdir(parents=True, exist_ok=True)
    image.save(target, quality=92)


def nepali(per_product: int) -> list[tuple[str, str]]:
    files, token = [], ""
    while True:
        query = "?pageSize=200" + (f"&pageToken={urllib.parse.quote(token)}" if token else "")
        page = json.loads(get(f"{KAGGLE}/list/{NEPALI}{query}"))
        files += [entry["name"] for entry in page.get("datasetFiles", [])]
        token = page.get("nextPageToken") or page.get("nextPageTokenNullable") or ""
        if not token:
            break
    chosen = []
    for product in sorted({name.split("/")[0] for name in files}):
        names = sorted(name for name in files if name.startswith(product + "/"))
        for index, name in enumerate(spread(names, per_product)):
            url = f"{KAGGLE}/download/{NEPALI}?fileName={urllib.parse.quote(name, safe='')}"
            chosen.append((url, f"nepal_{product.lower()}_{index}.jpg"))
    return chosen


def tunisian(count: int) -> list[tuple[str, str]]:
    listing = json.loads(get(f"https://huggingface.co/api/datasets/{TUNISIAN}/tree/main/images?limit=1000"))
    names = sorted(e["path"] for e in listing if e["path"].lower().endswith(IMAGE_SUFFIXES))
    base = f"https://huggingface.co/datasets/{TUNISIAN}/resolve/main/"
    return [
        (base + urllib.parse.quote(name), f"tunisia_{index:02}.jpg")
        for index, name in enumerate(spread(names, count))
    ]


def from_archive(dataset: str, folder: str, prefix: str, count: int, after: int = 0) -> None:
    """
    These two are small archives, so each is fetched whole. ``after`` leaves out
    the photos an earlier sample of that size took.
    """
    if len(list(PHOTOS.glob(f"{prefix}_*.jpg"))) >= count:
        return
    with zipfile.ZipFile(io.BytesIO(get(f"{KAGGLE}/download/{dataset}"))) as archive:
        names = sorted(
            n for n in archive.namelist()
            if n.startswith(folder) and n.lower().endswith(IMAGE_SUFFIXES)
        )
        taken = set(spread(names, after)) if after else set()
        names = [name for name in names if name not in taken]
        for index, name in enumerate(spread(names, count)):
            save(archive.read(name), PHOTOS / f"{prefix}_{index:02}.jpg")


def english_packs(per_generic: int) -> None:
    """More of STRIPS: two photos of every generic, none of them in "strip"."""
    if list(PHOTOS.glob("english_*.jpg")):
        return
    with zipfile.ZipFile(io.BytesIO(get(f"{KAGGLE}/download/{STRIPS}"))) as archive:
        names = sorted(n for n in archive.namelist() if n.lower().endswith(IMAGE_SUFFIXES))
        taken = set(spread([n for n in names if n.startswith("medicine-images/")], 30))
        by_generic: dict[str, list[str]] = {}
        for name in names:
            size = max(Image.open(io.BytesIO(archive.read(name))).size)
            if name not in taken and size >= 440:
                by_generic.setdefault(name.split("/")[1], []).append(name)
        number = 0
        for generic in sorted(by_generic):
            for name in spread(by_generic[generic], per_generic):
                save(archive.read(name), PHOTOS / f"english_{number:03}.jpg")
                number += 1


def main() -> int:
    wanted = nepali(per_product=8) + tunisian(count=40)
    todo = [(url, PHOTOS / name) for url, name in wanted if not (PHOTOS / name).exists()]
    failures = 0

    def fetch(item):
        url, target = item
        try:
            save(get(url), target)
            return None
        except Exception as error:  # one bad photo must not stop the rest
            return f"{target.name}: {error}"

    with ThreadPoolExecutor(4) as pool:
        for problem in pool.map(fetch, todo):
            if problem:
                failures += 1
                print(problem, file=sys.stderr)
    from_archive(STRIPS, "medicine-images/", "strip", count=30)
    english_packs(per_generic=2)
    from_archive(FOIL, "real/", "foil", count=40)
    from_archive(FOIL, "real/", "test", count=30, after=40)
    print(f"{len(list(PHOTOS.glob('*.jpg')))} photos in {PHOTOS}, {failures} failed")
    return 1 if failures else 0


if __name__ == "__main__":
    raise SystemExit(main())
