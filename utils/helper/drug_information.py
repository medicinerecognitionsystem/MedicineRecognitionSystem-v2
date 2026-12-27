"""
The descriptions that come with the program: what each ingredient is for and who
should not use it.

They stand in an SQLite file, copied unchanged from version 3, which made it from
openFDA's drug labels (core/tools/descriptions in its repository). Nothing is
asked over the internet. The file is only read, and its texts have one point per
line.
"""

import sqlite3
from contextlib import closing
from pathlib import Path
from typing import Dict, List, NamedTuple, Optional

DESCRIPTIONS = Path(__file__).resolve().parents[2] / "MRS" / "database" / "ingredient_descriptions.db"
FORMAT = 1  # PRAGMA user_version

FOUND = "found"
NO_LABEL = "no_label"


class LabelLookup(NamedTuple):
    status: str
    info: Optional[Dict[str, str]] = None


class DrugInformation:
    def __init__(self, path: Path = DESCRIPTIONS):
        self.path = Path(path)
        with closing(self._open()) as db:
            if db.execute("PRAGMA user_version").fetchone()[0] != FORMAT:
                raise RuntimeError(f"{self.path} has another format")

    def lookup(self, generic_name: str) -> LabelLookup:
        """The description of an ingredient, or that there is none."""
        with closing(self._open()) as db:
            row = db.execute(
                "SELECT name, purpose, do_not_use FROM ingredient WHERE name = ?",
                (generic_name.lower(),),
            ).fetchone()
        if row is None:
            return LabelLookup(NO_LABEL)
        return LabelLookup(FOUND, dict(zip(("generic_name", "purpose", "do_not_use"), row)))

    def lookup_all(self, drug_names: List[str]) -> List[LabelLookup]:
        """
        One result per name, in order, so a medicine that was recognised is
        never lost because it has no description.
        """
        return [self.lookup(name) for name in drug_names]

    def _open(self) -> sqlite3.Connection:
        # Opened for each lookup: a connection belongs to one thread.
        return sqlite3.connect(f"{self.path.as_uri()}?mode=ro", uri=True)
