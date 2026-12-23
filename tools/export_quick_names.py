"""
Writes the medicine names the phone apps know, for their quick read:

    python tools/export_quick_names.py

One line per printed name: the name, a tab, and the name to show, spelled as the
server spells it. Nothing after the tab means "a known word, but not the medicine".
Run it again after changing the name lists or the matcher's spellings.
"""

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from utils.helper.medicine_matcher import NOT_THE_MEDICINE, MedicineMatcher, canonical  # noqa: E402

TARGETS = (
    ROOT / "swetsandhya/android/app/src/main/assets/quick_names.txt",
    ROOT / "swetsandhya/ios/SwetSandhya/Resources/quick_names.txt",
)


def quick_names(matcher: MedicineMatcher) -> str:
    return "".join(
        f"{name}\t{'' if name in NOT_THE_MEDICINE else canonical(name).title()}\n"
        for name in sorted(matcher.ingredients)
    )


if __name__ == "__main__":
    text = quick_names(MedicineMatcher())
    for target in TARGETS:
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text, encoding="utf-8", newline="\n")
    print(f"{len(text.splitlines())} names")
